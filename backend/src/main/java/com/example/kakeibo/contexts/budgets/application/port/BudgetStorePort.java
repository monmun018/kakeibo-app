package com.example.kakeibo.contexts.budgets.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BudgetStorePort {

    Optional<BudgetRecord> findByUserCategoryAndMonth(UUID userId, UUID categoryId, LocalDate monthStart);

    List<BudgetRecord> findByUserAndMonth(UUID userId, LocalDate monthStart);

    BudgetRecord save(BudgetRecord budget);

    record BudgetRecord(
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
    }
}
