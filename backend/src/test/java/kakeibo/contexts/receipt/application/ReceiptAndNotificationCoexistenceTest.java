package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.platform.realtime.RealtimeFrame;
import kakeibo.platform.realtime.RealtimeProperties;
import kakeibo.platform.realtime.RealtimeSessionCustomizer;
import kakeibo.platform.realtime.RealtimeSignal;
import kakeibo.platform.realtime.RealtimeStreamHub;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.ObjectMapper;

/**
 * Verifies shared {@code GET /events} coexistence between cursor-tracked Receipt replay frames and
 * cursor-neutral {@code notification.changed} thin signals without corrupting Receipt resume
 * cursors.
 */
class ReceiptAndNotificationCoexistenceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-11-14T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Test
    @SuppressWarnings("unchecked")
    void receiptToNotificationToReceiptResumesStrictlyFromReceiptCursor() throws Exception {
        InMemoryReceiptEventRepo eventRepo = new InMemoryReceiptEventRepo();
        AtomicReference<ReceiptEventStreamService> serviceRef = new AtomicReference<>();

        ObjectProvider<RealtimeSessionCustomizer> customizerProvider = mock(ObjectProvider.class);
        when(customizerProvider.orderedStream()).thenAnswer(inv -> List.of(serviceRef.get()).stream());

        ObjectMapper mapper = new ObjectMapper();
        RealtimeStreamHub hub =
                new RealtimeStreamHub(
                        new RealtimeProperties(), mapper, FIXED_CLOCK, customizerProvider);

        ReceiptEventStreamService receiptService =
                new ReceiptEventStreamService(eventRepo, hub, mapper, FIXED_CLOCK);
        serviceRef.set(receiptService);

        UUID ownerUuid = UUID.randomUUID();
        String ownerId = ownerUuid.toString();
        UUID receiptId = UUID.randomUUID();

        List<RealtimeFrame> firstConnectionFrames = new CopyOnWriteArrayList<>();
        CountDownLatch firstBatchLatch = new CountDownLatch(3);
        hub.createSubscription(
                ownerId,
                null,
                true,
                frame -> {
                    firstConnectionFrames.add(frame);
                    firstBatchLatch.countDown();
                });

        // Step 1: Emit Receipt #1 -> Receipt cursor advances to "1"
        receiptService.publishEvent(
                ownerId, "receipt.processing", 1L, receiptId, 1L, "{\"state\":\"PROCESSING\"}");

        // Step 2: Emit Notification thin signal -> cursor remains null so EventSource.lastEventId
        // stays "1"
        hub.deliverSignalLocal(
                ownerId,
                RealtimeSignal.thin(
                        "notification.changed", "notif-9", "evt-9", OffsetDateTime.now(FIXED_CLOCK)));

        assertThat(firstBatchLatch.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(firstConnectionFrames).hasSize(3);
        assertThat(firstConnectionFrames.get(0).eventType()).isEqualTo("stream.init");
        assertThat(firstConnectionFrames.get(0).sseCursorId()).isEqualTo("0");
        assertThat(firstConnectionFrames.get(1).eventType()).isEqualTo("receipt.processing");
        assertThat(firstConnectionFrames.get(1).sseCursorId()).isEqualTo("1");
        assertThat(firstConnectionFrames.get(2).eventType()).isEqualTo("notification.changed");
        assertThat(firstConnectionFrames.get(2).sseCursorId()).isNull();

        // Step 3: While client is disconnected, Receipt #2 commits; client reconnects with cursor "1"
        receiptService.publishEvent(
                ownerId,
                "receipt.failed",
                2L,
                receiptId,
                2L,
                "{\"state\":\"FAILED\",\"error\":\"OCR timeout\"}");

        List<RealtimeFrame> reconnectFrames = new CopyOnWriteArrayList<>();
        CountDownLatch reconnectLatch = new CountDownLatch(1);
        hub.createSubscription(
                ownerId,
                "1",
                true,
                frame -> {
                    reconnectFrames.add(frame);
                    reconnectLatch.countDown();
                });

        assertThat(reconnectLatch.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(reconnectFrames).hasSize(1);
        assertThat(reconnectFrames.get(0).eventType()).isEqualTo("receipt.failed");
        assertThat(reconnectFrames.get(0).sseCursorId()).isEqualTo("2");
        assertThat(reconnectFrames.get(0).dataJson()).contains("\"replayed\":true");
        assertThat(reconnectFrames.get(0).dataJson()).contains("\"reason\":\"OCR timeout\"");
    }

    private static final class InMemoryReceiptEventRepo implements ReceiptEventRepository {
        private final List<ReceiptEvent> events = new CopyOnWriteArrayList<>();
        private final AtomicLong cursor = new AtomicLong(0L);

        @Override
        public List<ReceiptEvent> findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(
                UUID ownerId, Long afterSequence) {
            return events.stream()
                    .filter(e -> e.getOwnerId().equals(ownerId) && e.getSequence() > afterSequence)
                    .toList();
        }

        @Override
        public List<ReceiptEvent> findUnpublishedEvents() {
            return List.of();
        }

        @Override
        public ReceiptEvent save(ReceiptEvent event) {
            events.add(event);
            cursor.updateAndGet(cur -> Math.max(cur, event.getSequence()));
            return event;
        }

        @Override
        public Optional<ReceiptEvent> findById(UUID id) {
            return events.stream().filter(e -> e.getId().equals(id)).findFirst();
        }

        @Override
        public long allocateNextSequence(UUID ownerId) {
            return cursor.incrementAndGet();
        }

        @Override
        public void upsertCursorSequence(UUID ownerId, long sequence) {
            cursor.set(sequence);
        }

        @Override
        public Optional<Long> findLastCursorSequence(UUID ownerId) {
            return Optional.of(cursor.get());
        }

        @Override
        public long findMaxSequenceByOwnerId(UUID ownerId) {
            return events.stream().mapToLong(ReceiptEvent::getSequence).max().orElse(0L);
        }

        @Override
        public List<ReceiptEvent> findByOwnerIdAndSequenceRange(
                UUID ownerId, long afterSequence, long upToSequence) {
            return events.stream()
                    .filter(
                            e ->
                                    e.getOwnerId().equals(ownerId)
                                            && e.getSequence() > afterSequence
                                            && e.getSequence() <= upToSequence)
                    .toList();
        }
    }
}
