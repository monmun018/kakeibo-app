package kakeibo.contexts.ledger.budget.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Versioned Budget integration event emitted when category spending reaches or crosses a threshold.
 *
 * @param eventId unique identifier for this event instance
 * @param userId owner of the budget and spending
 * @param budgetId identifier of the evaluated budget
 * @param month calendar month formatted as {@code yyyy-MM}
 * @param threshold threshold reached (80 or 100)
 * @param occurredAt timestamp when threshold was reached or evaluated
 */
public record BudgetThresholdReachedV1(
    UUID eventId,
    UUID userId,
    UUID budgetId,
    String month,
    int threshold,
    OffsetDateTime occurredAt) {}
