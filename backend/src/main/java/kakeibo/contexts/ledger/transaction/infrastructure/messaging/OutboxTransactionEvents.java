package kakeibo.contexts.ledger.transaction.infrastructure.messaging;

import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionEvents;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Serializes Ledger domain facts into the shared outbox inside the caller's transaction. */
@Component
public final class OutboxTransactionEvents implements TransactionEvents {
  private static final String DELETED_ROUTING_KEY = "ledger.transaction.deleted.v1";
  private static final String BUDGET_IMPACT_ROUTING_KEY = "ledger.budget-impact.changed.v1";

  private final OutboxEventRepository events;
  private final ObjectMapper json;

  public OutboxTransactionEvents(OutboxEventRepository events, ObjectMapper json) {
    this.events = events;
    this.json = json;
  }

  /**
   * Persists the versioned Ledger contract with the deletion timestamp as both outbox timestamps.
   */
  @Override
  public void append(TransactionDeletedV1 event) {
    OutboxEventEntity row = new OutboxEventEntity();
    row.setEventId(event.eventId());
    row.setEventType("TransactionDeleted");
    row.setEventVersion(1);
    row.setRoutingKey(DELETED_ROUTING_KEY);
    row.setAggregateId(event.transactionId());
    row.setUserId(event.userId());
    row.setPayloadJson(write(event));
    row.setStatus("PENDING");
    row.setRetryCount(0);
    row.setCreatedAt(event.deletedAt());
    row.setUpdatedAt(event.deletedAt());
    events.save(row);
  }

  /**
   * Persists the versioned budget impact contract with the mutation timestamp as outbox timestamps.
   */
  @Override
  public void append(TransactionBudgetImpactChangedV1 event) {
    OutboxEventEntity row = new OutboxEventEntity();
    row.setEventId(event.eventId());
    row.setEventType("TransactionBudgetImpactChanged");
    row.setEventVersion(1);
    row.setRoutingKey(BUDGET_IMPACT_ROUTING_KEY);
    row.setAggregateId(event.transactionId());
    row.setUserId(event.userId());
    row.setPayloadJson(write(event));
    row.setStatus("PENDING");
    row.setRetryCount(0);
    row.setCreatedAt(event.occurredAt());
    row.setUpdatedAt(event.occurredAt());
    events.save(row);
  }

  private String write(Object event) {
    try {
      return json.writeValueAsString(event);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Failed to serialize transaction event", exception);
    }
  }
}
