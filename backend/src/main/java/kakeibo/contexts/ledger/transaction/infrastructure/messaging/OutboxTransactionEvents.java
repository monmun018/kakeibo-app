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
    private static final int TRANSACTION_EVENT_VERSION = 1;
    private static final String INITIAL_OUTBOX_STATUS = "PENDING";
    private static final int INITIAL_RETRY_COUNT = 0;

    private final OutboxEventRepository events;
    private final ObjectMapper json;

    /**
     * Constructs the outbox adapter that serializes and persists Ledger events inside the caller's
     * transaction.
     */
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
        row.setEventVersion(TRANSACTION_EVENT_VERSION);
        row.setRoutingKey(DELETED_ROUTING_KEY);
        row.setAggregateId(event.transactionId());
        row.setUserId(event.userId());
        row.setPayloadJson(write(event));
        row.setStatus(INITIAL_OUTBOX_STATUS);
        row.setRetryCount(INITIAL_RETRY_COUNT);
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
        row.setEventVersion(TRANSACTION_EVENT_VERSION);
        row.setRoutingKey(BUDGET_IMPACT_ROUTING_KEY);
        row.setAggregateId(event.transactionId());
        row.setUserId(event.userId());
        row.setPayloadJson(write(event));
        row.setStatus(INITIAL_OUTBOX_STATUS);
        row.setRetryCount(INITIAL_RETRY_COUNT);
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
