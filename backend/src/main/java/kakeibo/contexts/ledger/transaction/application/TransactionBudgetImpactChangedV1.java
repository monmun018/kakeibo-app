package kakeibo.contexts.ledger.transaction.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Versioned Ledger integration event emitted when transaction mutations affect monthly budgets.
 *
 * @param eventId unique identifier for this event instance
 * @param transactionId identifier of the affected transaction
 * @param userId owner of the transaction and affected budgets
 * @param affectedPeriods deterministic list of affected expense category and month periods
 * @param occurredAt timestamp when the mutation occurred
 */
public record TransactionBudgetImpactChangedV1(
        UUID eventId,
        UUID transactionId,
        UUID userId,
        List<AffectedBudgetPeriodV1> affectedPeriods,
        OffsetDateTime occurredAt) {

    /**
     * Represents an affected expense category and calendar month period.
     *
     * @param categoryId identifier of the affected expense category
     * @param month target month formatted as {@code yyyy-MM}
     */
    public record AffectedBudgetPeriodV1(UUID categoryId, String month) {}
}
