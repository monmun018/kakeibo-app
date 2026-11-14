package kakeibo.contexts.ledger.budget.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Represents a monthly spending limit for one user-owned category. */
public record Budget(
        UUID id,
        UUID userId,
        UUID categoryId,
        String categoryName,
        BigDecimal amount,
        String period,
        LocalDate startDate,
        LocalDate endDate,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
    private static final String MONTHLY = "MONTHLY";

    /** Enforces the ownership, category, amount, and date range required by a budget. */
    public Budget {
        if (userId == null || categoryId == null) {
            throw new IllegalArgumentException("budget ownership and category are required");
        }
        if (categoryName == null || categoryName.isBlank()) {
            throw new IllegalArgumentException("budget category name is required");
        }
        if (amount == null) {
            throw new IllegalArgumentException("budget amount is required");
        }
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("budget date range is required");
        }
    }

    /** Creates a new monthly budget normalized to the supplied month's first and last day. */
    public static Budget monthly(
            UUID userId,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            LocalDate monthStart,
            OffsetDateTime now) {
        LocalDate start = monthStart.withDayOfMonth(1);
        return new Budget(
                null,
                userId,
                categoryId,
                categoryName,
                amount,
                MONTHLY,
                start,
                start.withDayOfMonth(start.lengthOfMonth()),
                now,
                now);
    }

    /** Changes the configured amount while preserving budget identity and month. */
    public Budget changeAmount(BigDecimal nextAmount, OffsetDateTime now) {
        return new Budget(
                id,
                userId,
                categoryId,
                categoryName,
                nextAmount,
                period,
                startDate,
                endDate,
                createdAt,
                now);
    }
}
