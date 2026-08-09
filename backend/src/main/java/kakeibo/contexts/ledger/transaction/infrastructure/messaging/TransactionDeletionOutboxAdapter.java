package kakeibo.contexts.ledger.transaction.infrastructure.messaging;

import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.contexts.ledger.transaction.application.port.TransactionDeletionOutboxPort;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Serializes Ledger deletion facts into the shared outbox inside the caller's transaction. */
@Component
public class TransactionDeletionOutboxAdapter implements TransactionDeletionOutboxPort {
  private static final String ROUTING_KEY = "ledger.transaction.deleted.v1";

  private final OutboxEventRepository events;
  private final ObjectMapper json;

  public TransactionDeletionOutboxAdapter(OutboxEventRepository events, ObjectMapper json) {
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
    row.setRoutingKey(ROUTING_KEY);
    row.setAggregateId(event.transactionId());
    row.setUserId(event.userId());
    row.setPayloadJson(write(event));
    row.setStatus("PENDING");
    row.setRetryCount(0);
    row.setCreatedAt(event.deletedAt());
    row.setUpdatedAt(event.deletedAt());
    events.save(row);
  }

  private String write(TransactionDeletedV1 event) {
    try {
      return json.writeValueAsString(event);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Failed to serialize transaction deletion event", exception);
    }
  }
}
