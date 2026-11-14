package kakeibo.contexts.receipt.infrastructure.messaging;

import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Maps application receipt facts to versioned platform outbox rows for RabbitMQ publication. */
@Component
@RequiredArgsConstructor
public class ReceiptEventOutboxAdapter implements ReceiptEventOutboxPort {
    private static final String READY_FOR_REVIEW_ROUTING_KEY = "receipt.review.ready.v1";
    private static final String READY_FOR_REVIEW_EVENT_TYPE = "ReceiptReadyForReview";
    private static final String JOB_QUEUED_EVENT_TYPE = "ReceiptOcrJobQueued";
    private static final int EVENT_VERSION_V1 = 1;
    private static final String INITIAL_OUTBOX_STATUS = "PENDING";
    private static final int INITIAL_RETRY_COUNT = 0;

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;
    private final ReceiptOcrProperties properties;

    @Override
    public void appendJobQueued(JobQueuedEvent event) {
        append(event);
    }

    /**
     * Serializes and persists the versioned receipt-ready event into the outbox within the
     * surrounding transaction.
     *
     * @throws IllegalStateException when the event payload cannot be serialized
     */
    @Override
    public void appendReadyForReview(ReceiptReadyForReviewV1 event) {
        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setEventId(event.eventId());
        outbox.setEventType(READY_FOR_REVIEW_EVENT_TYPE);
        outbox.setEventVersion(EVENT_VERSION_V1);
        outbox.setRoutingKey(READY_FOR_REVIEW_ROUTING_KEY);
        outbox.setAggregateId(event.receiptId());
        outbox.setUserId(event.userId());
        outbox.setPayloadJson(writeJson(event));
        outbox.setStatus(INITIAL_OUTBOX_STATUS);
        outbox.setRetryCount(INITIAL_RETRY_COUNT);
        outbox.setCreatedAt(event.occurredAt());
        outbox.setUpdatedAt(event.occurredAt());
        repository.save(outbox);
    }

    /** Builds and persists the exact version-1 receipt queued-event representation. */
    OutboxEventEntity append(JobQueuedEvent event) {
        ReceiptOcrJobQueuedEvent payload =
                new ReceiptOcrJobQueuedEvent(
                        event.jobId(),
                        event.receiptId(),
                        event.userId(),
                        event.objectKey(),
                        event.attemptNo(),
                        event.enqueuedAt());
        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setEventId(UuidGenerator.nextUuid());
        outbox.setEventType(JOB_QUEUED_EVENT_TYPE);
        outbox.setEventVersion(EVENT_VERSION_V1);
        outbox.setRoutingKey(properties.getRoutingKey());
        outbox.setAggregateId(event.receiptId());
        outbox.setUserId(event.userId());
        outbox.setPayloadJson(writeJson(payload));
        outbox.setStatus(INITIAL_OUTBOX_STATUS);
        outbox.setRetryCount(INITIAL_RETRY_COUNT);
        outbox.setCreatedAt(event.enqueuedAt());
        outbox.setUpdatedAt(event.enqueuedAt());
        return repository.save(outbox);
    }

    /** Fails the surrounding business transaction when the durable payload cannot be serialized. */
    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Failed to serialize receipt outbox event", exception);
        }
    }
}
