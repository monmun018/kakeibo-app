package kakeibo.contexts.ledger.budget.infrastructure.messaging;

import kakeibo.contexts.ledger.budget.application.BudgetThresholdEvents;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdReachedV1;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Serializes Budget threshold facts into the shared transactional outbox table. */
@Component
public class OutboxBudgetThresholdEvents implements BudgetThresholdEvents {
  private static final String ROUTING_KEY = "budget.threshold.reached.v1";

  private final OutboxEventRepository repository;
  private final ObjectMapper objectMapper;

  /**
   * Constructs the outbox adapter for budget threshold events.
   *
   * @param repository outbox persistence repository
   * @param objectMapper JSON serializer for outbox payloads
   */
  public OutboxBudgetThresholdEvents(OutboxEventRepository repository, ObjectMapper objectMapper) {
    this.repository = repository;
    this.objectMapper = objectMapper;
  }

  @Override
  public void append(BudgetThresholdReachedV1 event) {
    OutboxEventEntity entity = new OutboxEventEntity();
    entity.setEventId(event.eventId());
    entity.setEventType("BudgetThresholdReached");
    entity.setEventVersion(1);
    entity.setRoutingKey(ROUTING_KEY);
    entity.setAggregateId(event.budgetId());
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
      throw new IllegalStateException(
          "Failed to serialize budget threshold outbox event", exception);
    }
  }
}
