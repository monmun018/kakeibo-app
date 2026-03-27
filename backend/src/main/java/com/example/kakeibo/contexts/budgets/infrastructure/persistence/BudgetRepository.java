package com.example.kakeibo.contexts.budgets.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BudgetRepository extends JpaRepository<BudgetEntity, UUID> {
    List<BudgetEntity> findByUserIdAndStartDate(UUID userId, LocalDate startDate);

    Optional<BudgetEntity> findByUserIdAndCategoryIdAndStartDate(UUID userId, UUID categoryId, LocalDate startDate);
}
