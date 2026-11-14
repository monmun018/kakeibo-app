package kakeibo.contexts.ledger.budget.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Implements monthly budget aggregate persistence with JPA. */
@Repository
public class JpaBudgetRepository implements BudgetRepository {
    private final BudgetJpaRepository budgets;
    private final CategoryJpaRepository categories;

    /** Creates the JPA-backed budget repository. */
    public JpaBudgetRepository(BudgetJpaRepository budgets, CategoryJpaRepository categories) {
        this.budgets = budgets;
        this.categories = categories;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Budget> find(UUID userId, UUID categoryId, LocalDate monthStart) {
        return budgets
                .findByUserIdAndCategoryIdAndStartDate(userId, categoryId, monthStart)
                .map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Budget> findByUserAndMonth(UUID userId, LocalDate monthStart) {
        return budgets.findByUserIdAndStartDate(userId, monthStart).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Budget> findByUserId(UUID userId) {
        return budgets.findByUserId(userId).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional
    public Budget save(Budget budget) {
        BudgetEntity entity =
                budget.id() != null
                        ? budgets.findById(budget.id()).orElseGet(BudgetEntity::new)
                        : new BudgetEntity();
        entity.setUserId(budget.userId());
        entity.setCategory(requireCategory(budget.categoryId()));
        entity.setAmount(budget.amount());
        entity.setPeriod(budget.period());
        entity.setStartDate(budget.startDate());
        entity.setEndDate(budget.endDate());
        entity.setCreatedAt(budget.createdAt());
        entity.setUpdatedAt(budget.updatedAt());
        return toDomain(budgets.save(entity));
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID categoryId, LocalDate monthStart) {
        budgets
                .findByUserIdAndCategoryIdAndStartDate(userId, categoryId, monthStart)
                .ifPresent(budgets::delete);
    }

    @Override
    @Transactional
    public void deleteByUserId(UUID userId) {
        budgets.deleteByUserId(userId);
    }

    /** Resolves the mandatory category relationship while preserving its not-found contract. */
    private CategoryEntity requireCategory(UUID categoryId) {
        return categories
                .findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Category not found"));
    }

    /** Maps a budget row and its category relationship into the monthly budget aggregate. */
    private Budget toDomain(BudgetEntity entity) {
        return new Budget(
                entity.getId(),
                entity.getUserId(),
                entity.getCategory().getId(),
                entity.getCategory().getName(),
                entity.getAmount(),
                entity.getPeriod(),
                entity.getStartDate(),
                entity.getEndDate(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
