package kakeibo.contexts.receipt.infrastructure.messaging;

import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class ReceiptEventOutboxAdapter implements ReceiptEventOutboxPort {
  private final OutboxEventRepository repository;
  private final ObjectMapper objectMapper;
  private final ReceiptOcrProperties properties;

  @Override
  public void appendJobQueued(JobQueuedEvent event) {
    append(event);
  }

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
    outbox.setEventId(UUID.randomUUID());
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

  private String writeJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Failed to serialize receipt outbox event", exception);
    }
  }
}
