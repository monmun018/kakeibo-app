package kakeibo.platform.realtime;

import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * Shared transport hub managing authenticated per-user SSE connections, keepalive heartbeats,
 * bounded per-subscriber backpressure queues, adapter lifecycle hooks, and clean eviction.
 */
@Service
public class RealtimeStreamHub {

    private static final Logger log = LoggerFactory.getLogger(RealtimeStreamHub.class);

    private static final String STREAM_INIT_EVENT_TYPE = "stream.init";
    private static final String HEARTBEAT_COMMENT = "";
    private static final String STREAM_OPEN_COMMENT = "stream-open";
    private static final String LOG_UNKNOWN_TYPE = "unknown";

    private final RealtimeProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ObjectProvider<RealtimeSessionCustomizer> customizerProvider;
    private final RealtimeSessionGuard sessionGuard;
    private final Supplier<SseEmitter> emitterFactory;
    private final Executor deliveryExecutor;

    private final Map<String, List<RealtimeClientSession>> activeSubscribers =
            new ConcurrentHashMap<>();

    /**
     * Constructs the Spring-managed realtime transport hub backed by virtual threads for
     * non-blocking outbound SSE delivery.
     *
     * @param properties realtime transport configuration properties
     * @param objectMapper Jackson mapper for thin signal serialization
     * @param clock UTC clock for fallback handshake timestamps
     * @param customizerProvider lazy provider supplying registered context session customizers
     * @param sessionGuard batch verifier for revoked or expired streams
     */
    @Autowired
    public RealtimeStreamHub(
            RealtimeProperties properties,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<RealtimeSessionCustomizer> customizerProvider,
            RealtimeSessionGuard sessionGuard) {
        this(
                properties,
                objectMapper,
                clock,
                customizerProvider,
                sessionGuard,
                () -> new SseEmitter(properties.getEmitterTimeoutMs()),
                Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * Convenience constructor without an explicit session validator for isolated test suites.
     */
    public RealtimeStreamHub(
            RealtimeProperties properties,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<RealtimeSessionCustomizer> customizerProvider) {
        this(properties, objectMapper, clock, customizerProvider, sessionIds -> Set.of());
    }

    /**
     * Constructs a hub instance with explicit emitter and executor strategies for deterministic
     * unit testing of backpressure, disconnect cleanup, and customizer isolation.
     */
    RealtimeStreamHub(
            RealtimeProperties properties,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<RealtimeSessionCustomizer> customizerProvider,
            Supplier<SseEmitter> emitterFactory,
            Executor deliveryExecutor) {
        this(
                properties,
                objectMapper,
                clock,
                customizerProvider,
                sessionIds -> Set.of(),
                emitterFactory,
                deliveryExecutor);
    }

    /**
     * Constructs a hub instance with explicit session guard, emitter, and executor strategies
     * for deterministic unit tests of revocation and expiry enforcement.
     */
    RealtimeStreamHub(
            RealtimeProperties properties,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<RealtimeSessionCustomizer> customizerProvider,
            RealtimeSessionGuard sessionGuard,
            Supplier<SseEmitter> emitterFactory,
            Executor deliveryExecutor) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.customizerProvider = customizerProvider;
        this.sessionGuard = Objects.requireNonNull(sessionGuard, "sessionGuard must not be null");
        this.emitterFactory =
                Objects.requireNonNull(emitterFactory, "emitterFactory must not be null");
        this.deliveryExecutor =
                Objects.requireNonNull(deliveryExecutor, "deliveryExecutor must not be null");
    }

    /**
     * Opens a shared authenticated SSE subscription on {@code GET /events}, invoking all registered
     * {@link RealtimeSessionCustomizer} hooks and emitting an initial stream signal when needed.
     *
     * @param userId canonical authenticated owner identifier
     * @param lastEventId optional {@code Last-Event-ID} cursor header or query param value
     * @return configured {@link SseEmitter} streaming realtime frames for this subscriber
     */
    public SseEmitter createSubscription(String userId, String lastEventId) {
        return createSubscription(userId, null, lastEventId, true, null);
    }

    /**
     * Opens a shared authenticated SSE subscription bound to a session {@code familyId} on {@code GET /events}.
     *
     * @param userId canonical authenticated owner identifier
     * @param familyId session token family identifier used for ongoing validity enforcement
     * @param lastEventId optional {@code Last-Event-ID} cursor header or query param value
     * @return configured {@link SseEmitter} streaming realtime frames for this subscriber
     */
    public SseEmitter createSubscription(String userId, UUID familyId, String lastEventId) {
        return createSubscription(userId, familyId, lastEventId, true, null);
    }

    /**
     * Opens a subscription bound directly to a single session listener (used by legacy compatibility
     * paths and focused tests) with optional invocation of registered customizers.
     *
     * @param userId canonical owner identifier
     * @param lastEventId optional cursor value
     * @param invokeCustomizers whether registered {@link RealtimeSessionCustomizer} beans should run
     * @param listener optional in-memory callback invoked for every queued frame
     * @return configured {@link SseEmitter}
     */
    public SseEmitter createSubscription(
            String userId,
            String lastEventId,
            boolean invokeCustomizers,
            Consumer<RealtimeFrame> listener) {
        return createSubscription(userId, null, lastEventId, invokeCustomizers, listener);
    }

    /**
     * Opens a session-bound subscription with optional invocation of registered customizers and a
     * local listener callback.
     */
    public SseEmitter createSubscription(
            String userId,
            UUID familyId,
            String lastEventId,
            boolean invokeCustomizers,
            Consumer<RealtimeFrame> listener) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("SSE subscriber userId must not be blank");
        }

        // Step 1: Allocate SSE emitter and bounded per-subscriber session
        SseEmitter emitter = emitterFactory.get();
        RealtimeClientSession session =
                new RealtimeClientSession(
                        userId,
                        familyId,
                        emitter,
                        listener,
                        Math.max(1, properties.getMaxSubscriberQueueSize()));

        // Step 2: Register session for live routing and lifecycle cleanup callbacks
        activeSubscribers.compute(userId, (id, sessions) -> {
            List<RealtimeClientSession> subscribers =
                    sessions == null ? new CopyOnWriteArrayList<>() : sessions;
            subscribers.add(session);
            return subscribers;
        });
        emitter.onCompletion(() -> removeAndCloseSession(session));
        emitter.onTimeout(() -> removeAndCloseSession(session));
        emitter.onError(err -> removeAndCloseSession(session));

        // Step 3: Execute customizer replay handshakes under session lock before flushing initial
        // bytes
        if (invokeCustomizers) {
            initializeCustomizers(session, userId, lastEventId);
        }

        return emitter;
    }

    /**
     * Delivers a pre-serialized frame to all active local SSE sessions belonging to {@code
     * frame.userId()}.
     *
     * @param frame serialized SSE frame to enqueue
     */
    public void deliverLocal(RealtimeFrame frame) {
        if (frame == null) {
            return;
        }
        List<RealtimeClientSession> sessions = activeSubscribers.get(frame.userId());
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        for (RealtimeClientSession session : sessions) {
            session.enqueueLive(frame);
        }
    }

    /**
     * Serializes a thin signal into a cursor-neutral {@link RealtimeFrame} and delivers it to all
     * active local SSE sessions belonging to {@code userId}.
     *
     * @param userId canonical authenticated owner identifier
     * @param signal validated thin signal envelope
     */
    public void deliverSignalLocal(String userId, RealtimeSignal signal) {
        if (userId == null || userId.isBlank() || signal == null) {
            return;
        }
        List<RealtimeClientSession> sessions = activeSubscribers.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        String json = serializeSignal(signal);
        RealtimeFrame frame = new RealtimeFrame(userId, signal.type(), null, json);
        for (RealtimeClientSession session : sessions) {
            session.enqueueLive(frame);
        }
    }

    /**
     * Sends periodic SSE keepalive comments without advancing replay cursors so intermediate proxies
     * keep idle streams open. A single validity check covers all family-bound streams on this replica.
     */
    @Scheduled(fixedDelayString = "${app.realtime.heartbeat-delay-ms:20000}")
    public void sendHeartbeats() {
        List<RealtimeClientSession> subscribers =
                activeSubscribers.values().stream().flatMap(List::stream).toList();
        Set<UUID> familyIds = subscribers.stream()
                .map(session -> session.familyId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> activeFamilyIds = findActiveSessionIds(familyIds);
        for (RealtimeClientSession session : subscribers) {
            if (session.familyId != null && !activeFamilyIds.contains(session.familyId)) {
                session.close(true);
            } else {
                session.enqueueCommentIfIdle(HEARTBEAT_COMMENT);
            }
        }
    }

    private Set<UUID> findActiveSessionIds(Set<UUID> familyIds) {
        if (familyIds.isEmpty()) {
            return Set.of();
        }
        try {
            return Objects.requireNonNull(sessionGuard.findActiveSessionIds(familyIds));
        } catch (RuntimeException ex) {
            log.warn(
                    "Closing family-bound SSE streams after session batch verification failed families={} errorType={}",
                    familyIds.size(),
                    ex.getClass().getSimpleName());
            return Set.of();
        }
    }

    /**
     * Terminates active local SSE subscriptions after session revocation commits.
     *
     * @param userId canonical authenticated owner identifier
     * @param familyId revoked family, or {@code null} when all of the user's sessions were revoked
     */
    public void evictRevokedSubscriptions(String userId, UUID familyId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        List<RealtimeClientSession> sessions = activeSubscribers.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        for (RealtimeClientSession session : sessions) {
            if (familyId == null || familyId.equals(session.familyId)) {
                session.close(true);
            }
        }
    }

    /**
     * Returns the count of currently attached local SSE sessions for the given user.
     *
     * @param userId canonical owner identifier
     * @return active subscriber count on this replica
     */
    public int getActiveSubscriberCount(String userId) {
        if (userId == null) {
            return 0;
        }
        List<RealtimeClientSession> sessions = activeSubscribers.get(userId);
        return sessions == null ? 0 : sessions.size();
    }

    private void initializeCustomizers(
            RealtimeClientSession session, String userId, String lastEventId) {
        synchronized (session) {
            boolean anyInitialControlFrame = false;
            if (customizerProvider != null) {
                for (RealtimeSessionCustomizer customizer :
                        customizerProvider.orderedStream().toList()) {
                    try {
                        RealtimeSessionHook hook = customizer.openSession(session, userId, lastEventId);
                        if (hook != null) {
                            session.addHook(hook);
                            if (hook.emittedInitialControlFrame()) {
                                anyInitialControlFrame = true;
                            }
                        }
                    } catch (Exception ex) {
                        log.warn(
                                "Realtime customizer adapterId={} failed during openSession for userId={}: {}",
                                customizer.adapterId(),
                                userId,
                                ex.getMessage());
                    }
                }
            }

            // Step 3a: Ensure fresh connections without a customizer control frame receive
            // stream.init so frontend invalidates active queries after subscribe
            if (!anyInitialControlFrame && lastEventId == null) {
                RealtimeSignal initSignal =
                        RealtimeSignal.thin(STREAM_INIT_EVENT_TYPE, OffsetDateTime.now(clock));
                session.enqueueReplay(
                        new RealtimeFrame(
                                userId, STREAM_INIT_EVENT_TYPE, null, serializeSignal(initSignal)));
            } else if (!session.hasQueuedOrEmittedFrame()) {
                // Step 3b: Flush SSE comment headers immediately on empty resume so BFF fetch()
                // resolves without waiting for the 20s heartbeat
                session.enqueueCommentIfIdle(STREAM_OPEN_COMMENT);
            }
        }
    }

    private String serializeSignal(RealtimeSignal signal) {
        try {
            return objectMapper.writeValueAsString(signal);
        } catch (Exception ex) {
            String signalType = signal != null ? signal.type() : LOG_UNKNOWN_TYPE;
            throw new IllegalStateException(
                    "Failed to serialize realtime signal type=" + signalType, ex);
        }
    }

    private void removeAndCloseSession(RealtimeClientSession session) {
        session.close(false);
    }

    private void removeFromActiveSubscribers(String userId, RealtimeClientSession session) {
        activeSubscribers.computeIfPresent(userId, (id, sessions) -> {
            sessions.remove(session);
            return sessions.isEmpty() ? null : sessions;
        });
    }

    private record OutboundEntry(RealtimeFrame frame, String comment) {
        static OutboundEntry ofFrame(RealtimeFrame frame) {
            return new OutboundEntry(frame, null);
        }

        static OutboundEntry ofComment(String comment) {
            return new OutboundEntry(null, comment);
        }
    }

    /**
     * Bounded, non-blocking per-subscriber outbound queue and drain coordinator isolating slow
     * consumers from publishers and sibling connections.
     */
    private final class RealtimeClientSession implements RealtimeSubscriptionHandle {
        private final String userId;
        private final UUID familyId;
        private final SseEmitter emitter;
        private final Consumer<RealtimeFrame> listener;
        private final BlockingQueue<OutboundEntry> queue;
        private final List<RealtimeSessionHook> hooks = new ArrayList<>();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final AtomicBoolean draining = new AtomicBoolean(false);
        private final AtomicBoolean emittedFrame = new AtomicBoolean(false);

        private RealtimeClientSession(
                String userId,
                UUID familyId,
                SseEmitter emitter,
                Consumer<RealtimeFrame> listener,
                int maxQueueSize) {
            this.userId = userId;
            this.familyId = familyId;
            this.emitter = emitter;
            this.listener = listener;
            this.queue = new ArrayBlockingQueue<>(maxQueueSize);
        }

        @Override
        public String userId() {
            return userId;
        }

        @Override
        public void enqueueReplay(RealtimeFrame frame) {
            if (frame == null) {
                return;
            }
            emittedFrame.set(true);
            enqueueEntry(OutboundEntry.ofFrame(frame));
        }

        @Override
        public void enqueueLive(RealtimeFrame frame) {
            if (frame == null) {
                return;
            }
            emittedFrame.set(true);
            enqueueEntry(OutboundEntry.ofFrame(frame));
        }

        @Override
        public boolean isClosed() {
            return closed.get();
        }

        synchronized void addHook(RealtimeSessionHook hook) {
            if (closed.get()) {
                closeHookQuietly(hook);
                return;
            }
            hooks.add(hook);
        }

        boolean hasQueuedOrEmittedFrame() {
            return emittedFrame.get();
        }

        void enqueueCommentIfIdle(String comment) {
            if (closed.get() || queue.remainingCapacity() == 0) {
                return;
            }
            if (queue.offer(OutboundEntry.ofComment(comment))) {
                scheduleDrain();
            }
        }

        private void enqueueEntry(OutboundEntry entry) {
            if (closed.get()) {
                return;
            }
            // Step 1: Enforce bounded buffer capacity; evict slow subscribers cleanly so reconnect
            // triggers REST resync
            if (!queue.offer(entry)) {
                log.warn(
                        "Evicting slow SSE subscriber userId={} after bounded queue overflow",
                        userId);
                close(true);
                return;
            }
            // Step 2: Schedule single-consumer async delivery
            scheduleDrain();
        }

        private void scheduleDrain() {
            if (closed.get()) {
                return;
            }
            if (draining.compareAndSet(false, true)) {
                deliveryExecutor.execute(this::drainLoop);
            }
        }

        private void drainLoop() {
            try {
                while (!closed.get()) {
                    OutboundEntry entry = queue.poll();
                    if (entry == null) {
                        draining.set(false);
                        if (queue.isEmpty()
                                || closed.get()
                                || !draining.compareAndSet(false, true)) {
                            return;
                        }
                        continue;
                    }
                    deliverEntry(entry);
                }
            } finally {
                draining.set(false);
            }
        }

        private void deliverEntry(OutboundEntry entry) {
            if (entry.comment() != null) {
                if (emitter != null) {
                    try {
                        emitter.send(SseEmitter.event().comment(entry.comment()));
                    } catch (IOException | IllegalStateException ex) {
                        close(false);
                    }
                }
                return;
            }

            RealtimeFrame frame = entry.frame();
            if (listener != null) {
                try {
                    listener.accept(frame);
                } catch (Exception ex) {
                    log.warn(
                            "Error in realtime subscriber callback userId={} eventType={}: {}",
                            userId,
                            frame.eventType(),
                            ex.getMessage());
                }
            }

            if (emitter != null && !closed.get()) {
                try {
                    SseEmitter.SseEventBuilder builder =
                            SseEmitter.event().name(frame.eventType()).data(frame.dataJson());
                    if (frame.sseCursorId() != null && !frame.sseCursorId().isBlank()) {
                        builder.id(frame.sseCursorId());
                    }
                    emitter.send(builder);
                } catch (Exception ex) {
                    close(false);
                }
            }
        }

        void close(boolean completeEmitter) {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            removeFromActiveSubscribers(userId, this);
            queue.clear();

            List<RealtimeSessionHook> hooksCopy;
            synchronized (this) {
                hooksCopy = List.copyOf(hooks);
                hooks.clear();
            }
            for (RealtimeSessionHook hook : hooksCopy) {
                closeHookQuietly(hook);
            }

            if (completeEmitter && emitter != null) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                }
            }
        }

        private void closeHookQuietly(RealtimeSessionHook hook) {
            try {
                hook.close();
            } catch (Exception ex) {
                log.warn("Error closing realtime session hook for userId={}: {}", userId, ex.getMessage());
            }
        }
    }
}
