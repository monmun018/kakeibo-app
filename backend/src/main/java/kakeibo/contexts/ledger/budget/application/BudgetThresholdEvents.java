package kakeibo.contexts.ledger.budget.application;

/** Records durable Budget integration events emitted during budget evaluation. */
public interface BudgetThresholdEvents {

    /**
     * Appends a budget threshold reached integration event to the durable outbox.
     *
     * @param event the threshold reached event to append
     */
    void append(BudgetThresholdReachedV1 event);
}
