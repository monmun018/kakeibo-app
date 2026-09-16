package kakeibo.contexts.receipt.infrastructure.messaging;

import com.github.f4b6a3.uuid.UuidCreator;
import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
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

  private final OutboxEventRepository repository;
  private final ObjectMapper objectMapper;
  private final ReceiptOcrProperties properties;

  @Override
  public void appendJobQueued(JobQueuedEvent event) {
    append(event);
  }

  @Override
  public void appendReadyForReview(ReceiptReadyForReviewV1 event) {
    OutboxEventEntity outbox = new OutboxEventEntity();
    outbox.setEventId(event.eventId());
    outbox.setEventType("ReceiptReadyForReview");
    outbox.setEventVersion(1);
    outbox.setRoutingKey(READY_FOR_REVIEW_ROUTING_KEY);
    outbox.setAggregateId(event.receiptId());
    outbox.setUserId(event.userId());
    outbox.setPayloadJson(writeJson(event));
    outbox.setStatus("PENDING");
    outbox.setRetryCount(0);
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
    outbox.setEventId(UuidCreator.getTimeOrderedEpoch());
    outbox.setEventType("ReceiptOcrJobQueued");
    outbox.setEventVersion(1);
    outbox.setRoutingKey(properties.getRoutingKey());
    outbox.setAggregateId(event.receiptId());
    outbox.setUserId(event.userId());
    outbox.setPayloadJson(writeJson(payload));
    outbox.setStatus("PENDING");
    outbox.setRetryCount(0);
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
