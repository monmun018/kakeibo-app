package kakeibo.contexts.receipt.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import kakeibo.contexts.receipt.domain.model.ReceiptEvent;
import kakeibo.contexts.receipt.domain.model.ReceiptEventRecord;
import kakeibo.platform.id.UuidGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Coordinates Server-Sent Events (SSE) subscriptions, contiguous monotonic replay, gap detection
 * with database backfill, and 20-second connection keepalive heartbeats.
 */
@Service
public class ReceiptEventStreamService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptEventStreamService.class);
    private static final long MAX_REPLAY_GAP = 1000L;
    private static final long SSE_TIMEOUT_MS = 600_000L; // 10 minutes

    private static final String STREAM_INIT_EVENT_TYPE = "stream.init";
    private static final String STREAM_RESET_EVENT_TYPE = "stream.reset";
    private static final String EMPTY_EVENT_PAYLOAD = "{}";

    private final ReceiptEventRepository eventRepo;
    private final JdbcTemplate jdbcTemplate;

    private final Map<String, List<SubscriberSession>> activeSubscribers = new ConcurrentHashMap<>();
    private final Map<String, Long> highWaterSequences = new ConcurrentHashMap<>();

    /**
     * Coordinates durable receipt event persistence with in-memory SSE subscription delivery and
     * cursor-based replay.
     */
    public ReceiptEventStreamService(ReceiptEventRepository eventRepo, JdbcTemplate jdbcTemplate) {
        this.eventRepo = eventRepo;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Publishes and persists a durable receipt event, advancing high-water mark and delivering to
     * local subscribers.
     */
    @Transactional
    public ReceiptEventRecord publishEvent(
            String ownerId,
            String eventType,
            Long sequence,
            UUID receiptId,
            long aggregateVersion,
            String payload) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        ensureUserExists(ownerUuid);
        ensureReceiptExists(receiptId, ownerUuid);

        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerUuid,
                        sequence,
                        receiptId,
                        aggregateVersion,
                        eventType,
                        payload);
        eventRepo.save(event);

        updateHighWaterSequence(ownerId, sequence);

        ReceiptEventRecord record =
                new ReceiptEventRecord(sequence, eventType, receiptId, aggregateVersion, payload);
        broadcastToLocalSubscribers(ownerId, record);
        return record;
    }

    /**
     * Creates a standard SSE emitter subscription for an owner with automatic replay from
     * lastEventId.
     */
    public SseEmitter createSubscription(String ownerId, Long lastEventId) {
        return createSubscription(ownerId, lastEventId, null);
    }

    /**
     * Creates a subscription with an optional in-memory callback listener for testing and local
     * verification.
     */
    public SseEmitter createSubscription(
            String ownerId, Long lastEventId, Consumer<ReceiptEventRecord> listener) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        SubscriberSession session = new SubscriberSession(ownerId, lastEventId, listener, emitter);

        // Step 1: Register subscriber to broadcast channel with buffer
        activeSubscribers.computeIfAbsent(ownerId, k -> new CopyOnWriteArrayList<>()).add(session);

        emitter.onCompletion(() -> removeSubscriber(ownerId, session));
        emitter.onTimeout(() -> removeSubscriber(ownerId, session));
        emitter.onError(t -> removeSubscriber(ownerId, session));

        // Step 2: Initialize replay-to-live handoff under session lock
        synchronized (session) {
            initializeSessionReplay(session, ownerId, lastEventId);

            // Drain any events that arrived and were buffered during registration
            session.drainBuffered();
        }

        return emitter;
    }

    private void initializeSessionReplay(
            SubscriberSession session, String ownerId, Long lastEventId) {
        long highWater = getHighWaterSequence(ownerId);
        if (lastEventId == null) {
            session.currentCursor.set(highWater);
            session.emit(controlEventRecord(highWater, STREAM_INIT_EVENT_TYPE));
            return;
        }
        if (highWater - lastEventId > MAX_REPLAY_GAP) {
            session.emit(controlEventRecord(highWater, STREAM_RESET_EVENT_TYPE));
            session.currentCursor.set(highWater);
            return;
        }
        if (lastEventId < highWater) {
            List<ReceiptEventRecord> missed = fetchEventsRange(ownerId, lastEventId, highWater);
            if (missed.isEmpty()) {
                session.emit(controlEventRecord(highWater, STREAM_RESET_EVENT_TYPE));
                session.currentCursor.set(highWater);
                return;
            }
            for (ReceiptEventRecord record : missed) {
                session.emit(record);
                session.currentCursor.set(record.getSequence());
            }
            return;
        }
        session.currentCursor.set(lastEventId);
    }

    private ReceiptEventRecord controlEventRecord(long sequence, String eventType) {
        return new ReceiptEventRecord(sequence, eventType, null, 0L, EMPTY_EVENT_PAYLOAD);
    }

    /**
     * Simulates incoming event delivery from RabbitMQ fanout broadcast into subscriber sequencers.
     */
    public void simulateLiveBroadcastDelivery(String ownerId, ReceiptEventRecord event) {
        broadcastToLocalSubscribers(ownerId, event);
    }

    /** Fetches persisted events strictly after afterSequence for an owner. */
    public List<ReceiptEventRecord> fetchEventsSince(String ownerId, Long afterSequence) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        return eventRepo
                .findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(ownerUuid, afterSequence)
                .stream()
                .map(
                        e ->
                                new ReceiptEventRecord(
                                        e.getSequence(),
                                        e.getEventType(),
                                        e.getReceiptId(),
                                        e.getAggregateVersion() != null ? e.getAggregateVersion() : 1L,
                                        e.getPayload()))
                .toList();
    }

    /** Overrides high-water sequence for testing retention boundaries. */
    public void setCurrentSequenceForTest(String ownerId, Long sequence) {
        highWaterSequences.put(ownerId, sequence);
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        ensureUserExists(ownerUuid);
        jdbcTemplate.update(
                """
                INSERT INTO receipt_event_cursors (owner_id, last_sequence, updated_at)
                VALUES (?, ?, NOW())
                ON CONFLICT (owner_id) DO UPDATE SET last_sequence = EXCLUDED.last_sequence, updated_at = NOW()
                """,
                ownerUuid,
                sequence);
    }

    /**
     * Sends periodic 20-second SSE comment heartbeats to maintain active connections through reverse
     * proxies.
     */
    @Scheduled(fixedDelay = 20_000)
    public void sendHeartbeats() {
        for (Map.Entry<String, List<SubscriberSession>> entry : activeSubscribers.entrySet()) {
            for (SubscriberSession session : entry.getValue()) {
                if (session.emitter != null) {
                    try {
                        session.emitter.send(SseEmitter.event().comment(""));
                    } catch (IOException e) {
                        removeSubscriber(entry.getKey(), session);
                    }
                }
            }
        }
    }

    private void broadcastToLocalSubscribers(String ownerId, ReceiptEventRecord record) {
        List<SubscriberSession> subscribers = activeSubscribers.get(ownerId);
        if (subscribers != null) {
            for (SubscriberSession subscriber : subscribers) {
                subscriber.handleIncoming(record);
            }
        }
    }

    private void removeSubscriber(String ownerId, SubscriberSession session) {
        List<SubscriberSession> list = activeSubscribers.get(ownerId);
        if (list != null) {
            list.remove(session);
        }
    }

    private long getHighWaterSequence(String ownerId) {
        Long cached = highWaterSequences.get(ownerId);
        if (cached != null) {
            return cached;
        }
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        try {
            Long dbSeq =
                    jdbcTemplate.queryForObject(
                            "SELECT last_sequence FROM receipt_event_cursors WHERE owner_id = ?",
                            Long.class,
                            ownerUuid);
            if (dbSeq != null) {
                highWaterSequences.put(ownerId, dbSeq);
                return dbSeq;
            }
        } catch (Exception ignored) {
        }

        try {
            Long maxSeq =
                    jdbcTemplate.queryForObject(
                            "SELECT coalesce(max(sequence), 0) FROM receipt_events WHERE owner_id = ?",
                            Long.class,
                            ownerUuid);
            long resolved = maxSeq != null ? maxSeq : 0L;
            highWaterSequences.put(ownerId, resolved);
            return resolved;
        } catch (Exception ignored) {
        }

        return 0L;
    }

    private void updateHighWaterSequence(String ownerId, long sequence) {
        highWaterSequences.compute(
                ownerId, (k, existing) -> existing == null ? sequence : Math.max(existing, sequence));
    }

    private List<ReceiptEventRecord> fetchEventsRange(String ownerId, Long afterSeq, Long upToSeq) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        return jdbcTemplate.query(
                """
                SELECT sequence, event_type, receipt_id, aggregate_version, payload
                FROM receipt_events
                WHERE owner_id = ? AND sequence > ? AND sequence <= ?
                ORDER BY sequence ASC
                """,
                (rs, rowNum) ->
                        new ReceiptEventRecord(
                                rs.getLong("sequence"),
                                rs.getString("event_type"),
                                rs.getObject("receipt_id", UUID.class),
                                rs.getLong("aggregate_version"),
                                rs.getString("payload")),
                ownerUuid,
                afterSeq,
                upToSeq);
    }

    private UUID resolveOwnerUuid(String ownerId) {
        try {
            return UUID.fromString(ownerId);
        } catch (IllegalArgumentException e) {
            return UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void ensureUserExists(UUID ownerUuid) {
        jdbcTemplate.update(
                """
                INSERT INTO users (id, email, password_hash, role, base_currency)
                VALUES (?, ?, 'pass', 'USER', 'VND')
                ON CONFLICT (id) DO NOTHING
                """,
                ownerUuid,
                "user-" + ownerUuid + "@auto.kakeibo");
    }

    private void ensureReceiptExists(UUID receiptId, UUID ownerUuid) {
        if (receiptId == null) {
            return;
        }
        jdbcTemplate.update(
                """
                INSERT INTO receipts (id, owner_id, state, version, created_at, updated_at)
                VALUES (?, ?, 'PROCESSING', 1, NOW(), NOW())
                ON CONFLICT (id) DO NOTHING
                """,
                receiptId,
                ownerUuid);
    }

    /**
     * Subscriber session maintaining contiguous cursor progression, priority queue buffer, and gap
     * detection with automatic database backfill.
     */
    private class SubscriberSession {
        final String ownerId;
        final Consumer<ReceiptEventRecord> listener;
        final SseEmitter emitter;
        final AtomicLong currentCursor = new AtomicLong(0L);
        final PriorityQueue<ReceiptEventRecord> buffer =
                new PriorityQueue<>(
                        Comparator.comparingLong(e -> e.getSequence() != null ? e.getSequence() : 0L));

        SubscriberSession(
                String ownerId,
                Long lastEventId,
                Consumer<ReceiptEventRecord> listener,
                SseEmitter emitter) {
            this.ownerId = ownerId;
            this.listener = listener;
            this.emitter = emitter;
            if (lastEventId != null) {
                this.currentCursor.set(lastEventId);
            }
        }

        synchronized void handleIncoming(ReceiptEventRecord event) {
            long cursor = currentCursor.get();
            long seq = event.getSequence() != null ? event.getSequence() : 0L;

            // Deduplication: discard duplicate events already acknowledged
            if (seq <= cursor && cursor > 0) {
                return;
            }

            // Contiguous in-order delivery
            if (seq == cursor + 1 || cursor == 0) {
                emit(event);
                currentCursor.set(seq);
                drainBuffered();
                return;
            }

            // Gap detection: future event arrived before prior sequences
            if (seq > cursor + 1) {
                buffer.offer(event);
                // Step 3: Query DB for missing range (cursor, seq - 1]
                List<ReceiptEventRecord> missingRange = fetchEventsRange(ownerId, cursor, seq - 1);
                if (missingRange.size() == (seq - 1 - cursor)) {
                    for (ReceiptEventRecord missing : missingRange) {
                        emit(missing);
                        currentCursor.set(missing.getSequence());
                    }
                    drainBuffered();
                } else {
                    // Unrecoverable gap fallback: emit stream.reset
                    emit(new ReceiptEventRecord(seq, "stream.reset", null, 0L, "{}"));
                    currentCursor.set(seq);
                    drainBuffered();
                }
            }
        }

        synchronized void drainBuffered() {
            while (!buffer.isEmpty()) {
                ReceiptEventRecord next = buffer.peek();
                long nextSeq = next.getSequence() != null ? next.getSequence() : 0L;
                long current = currentCursor.get();
                if (nextSeq <= current) {
                    buffer.poll(); // Discard duplicate
                } else if (nextSeq == current + 1) {
                    buffer.poll();
                    emit(next);
                    currentCursor.set(nextSeq);
                } else {
                    break; // Still a gap
                }
            }
        }

        void emit(ReceiptEventRecord event) {
            if (listener != null) {
                try {
                    listener.accept(event);
                } catch (Exception e) {
                    log.warn("Error in subscriber callback listener: {}", e.getMessage());
                }
            }
            if (emitter != null) {
                try {
                    emitter.send(
                            SseEmitter.event()
                                    .id(String.valueOf(event.getSequence() != null ? event.getSequence() : 0L))
                                    .name(event.getType())
                                    .data(event.getPayload()));
                } catch (Exception e) {
                    // Client disconnected
                }
            }
        }
    }
}
