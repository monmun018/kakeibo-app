package kakeibo.contexts.dataportability.shared.infrastructure.messaging;

import kakeibo.contexts.dataportability.shared.application.ExportJobCompletedV1;
import kakeibo.contexts.dataportability.shared.application.ExportJobEvents;
import kakeibo.contexts.dataportability.shared.application.ExportJobFailedV1;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Serializes export job lifecycle events to the durable transactional outbox. */
@Component
public class OutboxExportJobEvents implements ExportJobEvents {
  private static final String COMPLETED_ROUTING_KEY = "export.job.completed.v1";
  private static final String FAILED_ROUTING_KEY = "export.job.failed.v1";

  private final OutboxEventRepository repository;
  private final ObjectMapper objectMapper;

  /**
   * Constructs the outbox adapter for export job events.
   *
   * @param repository outbox persistence repository
   * @param objectMapper JSON serializer for outbox payloads
   */
  public OutboxExportJobEvents(OutboxEventRepository repository, ObjectMapper objectMapper) {
    this.repository = repository;
    this.objectMapper = objectMapper;
  }

  @Override
  public void append(ExportJobCompletedV1 event) {
    OutboxEventEntity entity = new OutboxEventEntity();
    entity.setEventId(event.eventId());
    entity.setEventType("ExportJobCompleted");
    entity.setEventVersion(1);
    entity.setRoutingKey(COMPLETED_ROUTING_KEY);
    entity.setAggregateId(event.exportJobId());
    entity.setUserId(event.userId());
    entity.setPayloadJson(writeJson(event));
    entity.setStatus("PENDING");
    entity.setRetryCount(0);
    entity.setCreatedAt(event.occurredAt());
    entity.setUpdatedAt(event.occurredAt());
    repository.save(entity);
  }

  @Override
  public void append(ExportJobFailedV1 event) {
    OutboxEventEntity entity = new OutboxEventEntity();
    entity.setEventId(event.eventId());
    entity.setEventType("ExportJobFailed");
    entity.setEventVersion(1);
    entity.setRoutingKey(FAILED_ROUTING_KEY);
    entity.setAggregateId(event.exportJobId());
    entity.setUserId(event.userId());
    entity.setPayloadJson(writeJson(event));
    entity.setStatus("PENDING");
    entity.setRetryCount(0);
    entity.setCreatedAt(event.occurredAt());
    entity.setUpdatedAt(event.occurredAt());
    repository.save(entity);
  }

  private String writeJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Failed to serialize export job outbox event", exception);
    }
  }
}
