package kakeibo.platform.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit tests verifying {@link RealtimeStreamHub} connection lifecycle, cross-user isolation,
 * adapter extension hooks, listener error isolation, and bounded subscriber backpressure.
 */
class RealtimeStreamHubTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-11-14T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @SuppressWarnings("unchecked")
    private static ObjectProvider<RealtimeSessionCustomizer> customizersOf(
            RealtimeSessionCustomizer... customizers) {
        ObjectProvider<RealtimeSessionCustomizer> provider = mock(ObjectProvider.class);
        org.mockito.Mockito.when(provider.orderedStream())
                .thenAnswer(inv -> List.of(customizers).stream());
        return provider;
    }

    @Test
    void emitsStreamInitAndIsolatesUsersAcrossThinSignals() {
        RealtimeProperties props = new RealtimeProperties();
        RealtimeStreamHub hub =
                new RealtimeStreamHub(
                        props,
                        new ObjectMapper(),
                        FIXED_CLOCK,
                        customizersOf(),
                        () -> new SseEmitter(60_000L),
                        Runnable::run);

        List<RealtimeFrame> userAFrames = new CopyOnWriteArrayList<>();
        List<RealtimeFrame> userBFrames = new CopyOnWriteArrayList<>();

        hub.createSubscription("user-a", null, true, userAFrames::add);
        hub.createSubscription("user-b", null, true, userBFrames::add);

        hub.deliverSignalLocal(
                "user-a",
                RealtimeSignal.thin(
                        "notification.changed", "notif-1", "evt-1", OffsetDateTime.now(FIXED_CLOCK)));

        assertThat(userAFrames).hasSize(2);
        assertThat(userAFrames.get(0).eventType()).isEqualTo("stream.init");
        assertThat(userAFrames.get(1).eventType()).isEqualTo("notification.changed");
        assertThat(userAFrames.get(1).sseCursorId()).isNull();
        assertThat(userAFrames.get(1).dataJson()).contains("\"type\":\"notification.changed\"");
        assertThat(userAFrames.get(1).dataJson()).contains("\"schemaVersion\":1");

        // User B receives only its own stream.init, never User A's signal
        assertThat(userBFrames).hasSize(1);
        assertThat(userBFrames.get(0).eventType()).isEqualTo("stream.init");
    }

    @Test
    void supportsMultipleAdaptersAndIsolatesFailingAdapterAndListener() {
        AtomicBoolean hookClosed = new AtomicBoolean(false);
        RealtimeSessionCustomizer brokenCustomizer =
                new RealtimeSessionCustomizer() {
                    @Override
                    public String adapterId() {
                        return "broken";
                    }

                    @Override
                    public RealtimeSessionHook openSession(
                            RealtimeSubscriptionHandle handle, String userId, String lastEventId) {
                        throw new IllegalStateException("Adapter initialization failure");
                    }
                };
        RealtimeSessionCustomizer sampleFeatureAdapter =
                new RealtimeSessionCustomizer() {
                    @Override
                    public String adapterId() {
                        return "export-jobs";
                    }

                    @Override
                    public RealtimeSessionHook openSession(
                            RealtimeSubscriptionHandle handle, String userId, String lastEventId) {
                        handle.enqueueReplay(
                                new RealtimeFrame(
                                        userId,
                                        "export.ready",
                                        "exp-1",
                                        "{\"type\":\"export.ready\",\"schemaVersion\":1}"));
                        return new RealtimeSessionHook() {
                            @Override
                            public boolean emittedInitialControlFrame() {
                                return true;
                            }

                            @Override
                            public void close() {
                                hookClosed.set(true);
                            }
                        };
                    }
                };

        RealtimeProperties props = new RealtimeProperties();
        RealtimeStreamHub hub =
                new RealtimeStreamHub(
                        props,
                        new ObjectMapper(),
                        FIXED_CLOCK,
                        customizersOf(brokenCustomizer, sampleFeatureAdapter),
                        () -> new SseEmitter(60_000L),
                        Runnable::run);

        List<RealtimeFrame> healthyFrames = new CopyOnWriteArrayList<>();
        hub.createSubscription(
                "user-1",
                null,
                true,
                frame -> {
                    throw new RuntimeException("Failing subscriber listener");
                });
        hub.createSubscription("user-1", null, true, healthyFrames::add);

        hub.deliverSignalLocal(
                "user-1", RealtimeSignal.thin("export.completed", OffsetDateTime.now(FIXED_CLOCK)));

        assertThat(hub.getActiveSubscriberCount("user-1")).isEqualTo(2);
        assertThat(healthyFrames).extracting(RealtimeFrame::eventType)
                .containsExactly("export.ready", "export.completed");
        assertThat(hookClosed.get()).isFalse();
    }

    @Test
    void evictsSlowSubscriberWhenBoundedQueueOverflowsWithoutBlockingFastSibling()
            throws Exception {
        RealtimeProperties props = new RealtimeProperties();
        props.setMaxSubscriberQueueSize(2);

        CountDownLatch slowBlocked = new CountDownLatch(1);
        CountDownLatch releaseSlow = new CountDownLatch(1);
        AtomicInteger emitterIndex = new AtomicInteger(0);
        Executor virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

        RealtimeStreamHub hub =
                new RealtimeStreamHub(
                        props,
                        new ObjectMapper(),
                        FIXED_CLOCK,
                        customizersOf(),
                        () -> {
                            if (emitterIndex.getAndIncrement() == 0) {
                                return new SseEmitter(60_000L) {
                                    @Override
                                    public void send(SseEventBuilder builder) throws IOException {
                                        slowBlocked.countDown();
                                        try {
                                            releaseSlow.await(5, TimeUnit.SECONDS);
                                        } catch (InterruptedException e) {
                                            Thread.currentThread().interrupt();
                                        }
                                    }
                                };
                            }
                            return new SseEmitter(60_000L);
                        },
                        virtualExecutor);

        List<RealtimeFrame> fastFrames = new CopyOnWriteArrayList<>();
        hub.createSubscription("user-1", null, true, null);
        hub.createSubscription("user-1", null, true, fastFrames::add);

        assertThat(slowBlocked.await(2, TimeUnit.SECONDS)).isTrue();
        awaitCondition(() -> !fastFrames.isEmpty(), 2_000L);

        // Fill slow subscriber queue beyond maxSubscriberQueueSize=2 while waiting for the healthy
        // sibling to drain each frame so CI scheduling jitter cannot overflow the healthy queue
        for (int i = 0; i < 4; i++) {
            hub.deliverSignalLocal(
                    "user-1",
                    RealtimeSignal.thin(
                            "notification.changed",
                            "res-" + i,
                            "evt-" + i,
                            OffsetDateTime.now(FIXED_CLOCK)));
            int expectedFastCount = i + 2;
            awaitCondition(() -> fastFrames.size() >= expectedFastCount, 2_000L);
        }

        // Fast subscriber remains connected and receives all events while slow subscriber is evicted
        awaitCondition(
                () -> hub.getActiveSubscriberCount("user-1") == 1 && fastFrames.size() >= 5,
                2_000L);
        assertThat(hub.getActiveSubscriberCount("user-1")).isEqualTo(1);
        assertThat(fastFrames.size()).isGreaterThanOrEqualTo(5);

        releaseSlow.countDown();
    }

    private static void awaitCondition(
            java.util.function.BooleanSupplier condition, long timeoutMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < deadline) {
            Thread.sleep(5);
        }
    }
}
