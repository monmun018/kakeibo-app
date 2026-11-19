package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptEventRecord;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.realtime.RealtimeFrame;
import kakeibo.platform.realtime.RealtimeSessionCustomizer;
import kakeibo.platform.realtime.RealtimeSessionHook;
import kakeibo.platform.realtime.RealtimeSignal;
import kakeibo.platform.realtime.RealtimeStreamHub;
import kakeibo.platform.realtime.RealtimeSubscriptionHandle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Coordinates durable receipt event persistence, cursor-based contiguous replay, gap detection with
 * database backfill, and integration as a {@link RealtimeSessionCustomizer} on the shared SSE hub.
 */
@Service
public class ReceiptEventStreamService implements RealtimeSessionCustomizer {

    private static final Logger log = LoggerFactory.getLogger(ReceiptEventStreamService.class);

    private static final String ADAPTER_ID = "receipt";
    private static final long MAX_REPLAY_GAP = 1000L;
    private static final String STREAM_INIT_EVENT_TYPE = "stream.init";
    private static final String STREAM_RESET_EVENT_TYPE = "stream.reset";
    private static final String PAYLOAD_KEY_REPLAYED = "replayed";
    private static final String PAYLOAD_KEY_ERROR = "error";
    private static final String PAYLOAD_KEY_REASON = "reason";

    private final ReceiptEventRepository eventRepo;
    private final RealtimeStreamHub streamHub;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private final Map<String, List<ReceiptSubscriberSession>> activeSessions =
            new ConcurrentHashMap<>();
    private final Map<String, Long> highWaterSequences = new ConcurrentHashMap<>();

    /**
     * Constructs the receipt stream adapter backed by the durable event repository and shared SSE
     * transport hub.
     *
     * @param eventRepo durable outbox/replay event repository
     * @param streamHub shared transport hub managing SSE emitters and heartbeats
     * @param objectMapper Jackson mapper for stream envelope serialization
     * @param clock UTC clock used for normalized stream timestamps
     */
    public ReceiptEventStreamService(
            ReceiptEventRepository eventRepo,
            RealtimeStreamHub streamHub,
            ObjectMapper objectMapper,
            Clock clock) {
        this.eventRepo = eventRepo;
        this.streamHub = streamHub;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** {@inheritDoc} */
    @Override
    public String adapterId() {
        return ADAPTER_ID;
    }

    /**
     * Attaches a contiguous receipt cursor session to a shared {@link RealtimeStreamHub}
     * subscription, emitting missed replay frames or {@code stream.init}/{@code stream.reset}
     * control frames while preserving browser {@code Last-Event-ID} cursor semantics strictly on
     * receipt frames.
     */
    @Override
    public RealtimeSessionHook openSession(
            RealtimeSubscriptionHandle handle, String userId, String lastEventId) {
        Long parsedCursor = parseReceiptCursor(lastEventId);
        ReceiptSubscriberSession session = new ReceiptSubscriberSession(userId, parsedCursor, handle);
        boolean emittedInitialControl;
        synchronized (session) {
            activeSessions.compute(userId, (owner, current) -> {
                List<ReceiptSubscriberSession> subscribers =
                        current == null ? new CopyOnWriteArrayList<>() : current;
                subscribers.add(session);
                return subscribers;
            });
            try {
                emittedInitialControl = initializeSessionReplay(session, userId, parsedCursor);
                session.drainBuffered();
            } catch (RuntimeException ex) {
                removeSubscriber(userId, session);
                throw ex;
            }
        }

        boolean finalEmittedInitial = emittedInitialControl;
        return new RealtimeSessionHook() {
            @Override
            public boolean emittedInitialControlFrame() {
                return finalEmittedInitial;
            }

            @Override
            public void close() {
                removeSubscriber(userId, session);
            }
        };
    }

    /**
     * Persists a durable receipt event and publishes its signal in strict order.
     *
     * <p>The event row is saved to {@code eventRepo} before advancing the owner's in-memory
     * high-water mark and broadcasting to local stream subscribers, ensuring any persistence
     * failure rolls back the transaction and prevents premature or phantom live delivery.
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
     * lastEventId on the legacy {@code /receipts/events} endpoint via the shared hub.
     */
    public SseEmitter createSubscription(String ownerId, Long lastEventId) {
        return createSubscription(ownerId, null, lastEventId, null);
    }

    /**
     * Creates a session-bound SSE emitter subscription for an owner with automatic replay from
     * lastEventId on the legacy {@code /receipts/events} endpoint via the shared hub.
     */
    public SseEmitter createSubscription(String ownerId, UUID familyId, Long lastEventId) {
        return createSubscription(ownerId, familyId, lastEventId, null);
    }

    /**
     * Creates a subscription with an optional in-memory callback listener for testing and local
     * verification via the shared {@link RealtimeStreamHub}.
     */
    public SseEmitter createSubscription(
            String ownerId, Long lastEventId, Consumer<ReceiptEventRecord> listener) {
        return createSubscription(ownerId, null, lastEventId, listener);
    }

    /**
     * Creates a session-bound subscription with an optional in-memory callback listener for testing
     * and local verification via the shared {@link RealtimeStreamHub}.
     */
    public SseEmitter createSubscription(
            String ownerId, UUID familyId, Long lastEventId, Consumer<ReceiptEventRecord> listener) {
        String cursor = lastEventId != null ? String.valueOf(lastEventId) : null;
        Consumer<RealtimeFrame> adaptedListener =
                listener == null
                        ? null
                        : frame -> {
                            ReceiptEventRecord record = decodeReceiptRecord(frame);
                            if (record != null) {
                                listener.accept(record);
                            }
                        };
        return streamHub.createSubscription(ownerId, familyId, cursor, true, adaptedListener);
    }

    /**
     * Delivers an incoming live receipt event received from RabbitMQ fanout broadcast into
     * per-subscriber contiguous sequencers.
     */
    public void deliverLiveEvent(String ownerId, ReceiptEventRecord event) {
        updateHighWaterSequence(ownerId, event.sequence());
        broadcastToLocalSubscribers(ownerId, event);
    }

    /** Fetches persisted events strictly after the given sequence for an owner. */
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
    @Transactional
    public void setCurrentSequenceForTest(String ownerId, Long sequence) {
        highWaterSequences.put(ownerId, sequence);
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        eventRepo.upsertCursorSequence(ownerUuid, sequence);
    }

    /** Delegates keepalive heartbeats to the shared {@link RealtimeStreamHub}. */
    public void sendHeartbeats() {
        streamHub.sendHeartbeats();
    }

    private boolean initializeSessionReplay(
            ReceiptSubscriberSession session, String ownerId, Long lastEventId) {
        long highWater = getHighWaterSequence(ownerId);
        // Step 1: Fresh connection without cursor emits stream.init at current high-water mark
        if (lastEventId == null) {
            session.currentCursor.set(highWater);
            session.emitReplay(controlEventRecord(highWater, STREAM_INIT_EVENT_TYPE), false);
            return true;
        }
        // Step 2: Expired cursor beyond retention window forces client cache resync via stream.reset
        if (highWater - lastEventId > MAX_REPLAY_GAP) {
            session.emitReplay(controlEventRecord(highWater, STREAM_RESET_EVENT_TYPE), false);
            session.currentCursor.set(highWater);
            return true;
        }
        // Step 3: Replay missed sequence range (lastEventId, highWater] marked as historical replay
        if (lastEventId < highWater) {
            List<ReceiptEventRecord> missed = fetchEventsRange(ownerId, lastEventId, highWater);
            if (missed.isEmpty()) {
                session.emitReplay(controlEventRecord(highWater, STREAM_RESET_EVENT_TYPE), false);
                session.currentCursor.set(highWater);
                return true;
            }
            for (ReceiptEventRecord record : missed) {
                session.emitReplay(record, true);
                session.currentCursor.set(record.getSequence());
            }
            return false;
        }
        // Step 4: Client already caught up; track cursor for subsequent contiguous live delivery
        session.currentCursor.set(lastEventId);
        return false;
    }

    private ReceiptEventRecord controlEventRecord(long sequence, String eventType) {
        return new ReceiptEventRecord(sequence, eventType, null, 0L, "{}");
    }

    private void broadcastToLocalSubscribers(String ownerId, ReceiptEventRecord record) {
        List<ReceiptSubscriberSession> sessions = activeSessions.get(ownerId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        for (ReceiptSubscriberSession session : sessions) {
            if (!session.handle.isClosed()) {
                session.handleIncoming(record);
            }
        }
    }

    private void removeSubscriber(String ownerId, ReceiptSubscriberSession session) {
        activeSessions.computeIfPresent(ownerId, (owner, subscribers) -> {
            subscribers.remove(session);
            return subscribers.isEmpty() ? null : subscribers;
        });
    }

    /**
     * Resolves the highest persisted stream sequence for an owner via a three-tier fallback policy:
     * cursor table lookup first, max sequence aggregation second, and {@code 0L} baseline if both
     * stores are unavailable or uninitialized so new streams remain attachable.
     */
    private long getHighWaterSequence(String ownerId) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        // Step 1: Prefer the explicit persisted cursor table when present for O(1) lookup.
        try {
            var dbSeq = eventRepo.findLastCursorSequence(ownerUuid);
            if (dbSeq.isPresent()) {
                updateHighWaterSequence(ownerId, dbSeq.get());
                return highWaterSequences.get(ownerId);
            }
        } catch (Exception ignored) {
            // Fall through to aggregate max sequence lookup when cursor table is unavailable
        }

        // Step 2: Recover highest sequence from durable event log before falling back to zero.
        try {
            long resolved = eventRepo.findMaxSequenceByOwnerId(ownerUuid);
            updateHighWaterSequence(ownerId, resolved);
            return highWaterSequences.get(ownerId);
        } catch (Exception ignored) {
            // Tolerate empty/uninitialized store and start safely at sequence baseline 0L
        }

        return highWaterSequences.getOrDefault(ownerId, 0L);
    }

    private void updateHighWaterSequence(String ownerId, long sequence) {
        highWaterSequences.compute(
                ownerId, (k, existing) -> existing == null ? sequence : Math.max(existing, sequence));
    }

    private List<ReceiptEventRecord> fetchEventsRange(String ownerId, Long afterSeq, Long upToSeq) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        return eventRepo.findByOwnerIdAndSequenceRange(ownerUuid, afterSeq, upToSeq).stream()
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

    private Long parseReceiptCursor(String rawCursor) {
        if (rawCursor == null || rawCursor.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(rawCursor.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private UUID resolveOwnerUuid(String ownerId) {
        try {
            return UUID.fromString(ownerId);
        } catch (IllegalArgumentException e) {
            return UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        }
    }

    private RealtimeFrame toRealtimeFrame(
            String ownerId, ReceiptEventRecord event, boolean replayed) {
        long seq = event.getSequence() != null ? event.getSequence() : 0L;
        String cursorId = String.valueOf(seq);
        String receiptIdStr = event.getReceiptId() != null ? event.getReceiptId().toString() : null;

        Map<String, Object> parsedPayload = parsePayloadMap(event.getPayload());
        if (replayed || (parsedPayload.containsKey(PAYLOAD_KEY_ERROR)
                && !parsedPayload.containsKey(PAYLOAD_KEY_REASON))) {
            Map<String, Object> normalized = new LinkedHashMap<>(parsedPayload);
            if (replayed) {
                normalized.putIfAbsent(PAYLOAD_KEY_REPLAYED, Boolean.TRUE);
            }
            if (normalized.containsKey(PAYLOAD_KEY_ERROR)
                    && !normalized.containsKey(PAYLOAD_KEY_REASON)) {
                normalized.put(PAYLOAD_KEY_REASON, normalized.get(PAYLOAD_KEY_ERROR));
            }
            parsedPayload = normalized;
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", event.getType());
        envelope.put("schemaVersion", RealtimeSignal.DEFAULT_SCHEMA_VERSION);
        envelope.put("occurredAt", OffsetDateTime.now(clock).toString());
        envelope.put("resourceId", receiptIdStr);
        envelope.put("eventId", cursorId);
        envelope.put("receiptId", receiptIdStr);
        envelope.put("aggregateVersion", event.getAggregateVersion());
        envelope.put("payload", parsedPayload);

        String dataJson;
        try {
            dataJson = objectMapper.writeValueAsString(envelope);
        } catch (Exception ex) {
            dataJson = event.getPayload() != null ? event.getPayload() : "{}";
        }
        return new RealtimeFrame(ownerId, event.getType(), cursorId, dataJson);
    }

    private Map<String, Object> parsePayloadMap(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed =
                    objectMapper.readValue(rawPayload, new TypeReference<Map<String, Object>>() {});
            return parsed != null ? parsed : Map.of();
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private ReceiptEventRecord decodeReceiptRecord(RealtimeFrame frame) {
        if (frame == null) {
            return null;
        }
        Long sequence = parseReceiptCursor(frame.sseCursorId());
        try {
            Map<String, Object> envelope =
                    objectMapper.readValue(
                            frame.dataJson(), new TypeReference<Map<String, Object>>() {});
            if (envelope == null || !envelope.containsKey("aggregateVersion")) {
                return null;
            }
            UUID receiptId =
                    envelope.get("receiptId") != null
                            ? UUID.fromString(envelope.get("receiptId").toString())
                            : null;
            long version =
                    envelope.get("aggregateVersion") != null
                            ? Long.parseLong(envelope.get("aggregateVersion").toString())
                            : 0L;
            Object payloadObj = envelope.get("payload");
            String payloadJson =
                    payloadObj != null ? objectMapper.writeValueAsString(payloadObj) : "{}";
            return new ReceiptEventRecord(
                    sequence, frame.eventType(), receiptId, version, payloadJson);
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Per-subscriber contiguous sequencer maintaining cursor progression, priority-queue reorder
     * buffer, and database backfill before enqueuing onto {@link RealtimeSubscriptionHandle}.
     */
    private final class ReceiptSubscriberSession {
        private final String ownerId;
        private final RealtimeSubscriptionHandle handle;
        private final AtomicLong currentCursor = new AtomicLong(0L);
        private final PriorityQueue<ReceiptEventRecord> buffer =
                new PriorityQueue<>(
                        Comparator.comparingLong(e -> e.getSequence() != null ? e.getSequence() : 0L));

        private ReceiptSubscriberSession(
                String ownerId, Long lastEventId, RealtimeSubscriptionHandle handle) {
            this.ownerId = ownerId;
            this.handle = handle;
            if (lastEventId != null) {
                this.currentCursor.set(lastEventId);
            }
        }

        synchronized void handleIncoming(ReceiptEventRecord event) {
            long cursor = currentCursor.get();
            long seq = event.getSequence() != null ? event.getSequence() : 0L;

            // Step 1: Discard duplicate events already covered by the active cursor
            if (seq <= cursor && cursor > 0) {
                return;
            }

            // Step 2: Emit contiguous in-order delivery immediately
            if (seq == cursor + 1 || cursor == 0) {
                emitLive(event);
                currentCursor.set(seq);
                drainBuffered();
                return;
            }

            // Step 3: Buffer future event and backfill missing range (cursor, seq - 1] from DB
            if (seq > cursor + 1) {
                buffer.offer(event);
                List<ReceiptEventRecord> missingRange = fetchEventsRange(ownerId, cursor, seq - 1);
                if (missingRange.size() == (seq - 1 - cursor)) {
                    for (ReceiptEventRecord missing : missingRange) {
                        emitReplay(missing, true);
                        currentCursor.set(missing.getSequence());
                    }
                    drainBuffered();
                } else {
                    emitReplay(controlEventRecord(seq, STREAM_RESET_EVENT_TYPE), false);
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
                    buffer.poll();
                } else if (nextSeq == current + 1) {
                    buffer.poll();
                    emitLive(next);
                    currentCursor.set(nextSeq);
                } else {
                    break;
                }
            }
        }

        void emitReplay(ReceiptEventRecord event, boolean replayed) {
            handle.enqueueReplay(toRealtimeFrame(ownerId, event, replayed));
        }

        void emitLive(ReceiptEventRecord event) {
            handle.enqueueLive(toRealtimeFrame(ownerId, event, false));
        }
    }
}
