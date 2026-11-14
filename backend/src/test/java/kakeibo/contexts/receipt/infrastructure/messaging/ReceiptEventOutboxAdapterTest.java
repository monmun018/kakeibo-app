package kakeibo.contexts.receipt.infrastructure.messaging;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

class ReceiptEventOutboxAdapterTest {

    @Test
    void appendsVersionedReceiptJobEventToDurableOutbox() throws Exception {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.save(any(OutboxEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setRoutingKey("receipt.ocr.process");
        ReceiptEventOutboxAdapter adapter =
                new ReceiptEventOutboxAdapter(repository, new ObjectMapper(), properties);
        OffsetDateTime enqueuedAt = OffsetDateTime.of(2026, 8, 7, 12, 30, 0, 0, ZoneOffset.UTC);
        JobQueuedEvent event =
                new JobQueuedEvent(
                        UUID.fromString("61000000-0000-0000-0000-000000000001"),
                        UUID.fromString("61000000-0000-0000-0000-000000000002"),
                        UUID.fromString("61000000-0000-0000-0000-000000000003"),
                        "receipts/original.jpg",
                        2,
                        enqueuedAt);

        OutboxEventEntity saved = adapter.append(event);

        assertNotNull(saved.getEventId());
        assertEquals("ReceiptOcrJobQueued", saved.getEventType());
        assertEquals(1, saved.getEventVersion());
        assertEquals("receipt.ocr.process", saved.getRoutingKey());
        assertEquals(event.receiptId(), saved.getAggregateId());
        assertEquals(event.userId(), saved.getUserId());
        assertEquals("PENDING", saved.getStatus());
        ReceiptOcrJobQueuedEvent payload =
                new ObjectMapper().readValue(saved.getPayloadJson(), ReceiptOcrJobQueuedEvent.class);
        assertEquals(event.jobId(), payload.jobId());
        assertEquals(event.receiptId(), payload.receiptId());
        assertEquals(event.attemptNo(), payload.attemptNo());
        assertEquals(enqueuedAt, payload.enqueuedAt());
    }

    @Test
    void appendsReadyForReviewFactToDurableOutbox() throws Exception {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.save(any(OutboxEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setRoutingKey("receipt.ocr.process");
        ReceiptEventOutboxAdapter adapter =
                new ReceiptEventOutboxAdapter(repository, new ObjectMapper(), properties);

        UUID eventId = UUID.fromString("61000000-0000-0000-0000-000000000011");
        UUID userId = UUID.fromString("61000000-0000-0000-0000-000000000012");
        UUID receiptId = UUID.fromString("61000000-0000-0000-0000-000000000013");
        OffsetDateTime occurredAt = OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);
        ReceiptReadyForReviewV1 event =
                new ReceiptReadyForReviewV1(eventId, userId, receiptId, occurredAt);

        adapter.appendReadyForReview(event);

        verify(repository)
                .save(
                        ArgumentMatchers.argThat(
                                saved -> {
                                    assertEquals(eventId, saved.getEventId());
                                    assertEquals("ReceiptReadyForReview", saved.getEventType());
                                    assertEquals(1, saved.getEventVersion());
                                    assertEquals("receipt.review.ready.v1", saved.getRoutingKey());
                                    assertEquals(receiptId, saved.getAggregateId());
                                    assertEquals(userId, saved.getUserId());
                                    assertEquals("PENDING", saved.getStatus());
                                    assertEquals(0, saved.getRetryCount());
                                    assertEquals(occurredAt, saved.getCreatedAt());
                                    assertEquals(occurredAt, saved.getUpdatedAt());
                                    return true;
                                }));
    }
}
