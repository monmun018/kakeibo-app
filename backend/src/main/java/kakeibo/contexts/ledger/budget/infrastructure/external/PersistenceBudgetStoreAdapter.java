package kakeibo.contexts.ledger.budget.infrastructure.external;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.application.port.BudgetStorePort;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetEntity;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

@Component
public class PersistenceBudgetStoreAdapter implements BudgetStorePort {

  private final BudgetRepository budgetRepository;
  private final CategoryRepository categoryRepository;

  public PersistenceBudgetStoreAdapter(
      BudgetRepository budgetRepository, CategoryRepository categoryRepository) {
    this.budgetRepository = budgetRepository;
    this.categoryRepository = categoryRepository;
  }

  @Override
  public Optional<BudgetRecord> findByUserCategoryAndMonth(
      UUID userId, UUID categoryId, java.time.LocalDate monthStart) {
    return budgetRepository
        .findByUserIdAndCategoryIdAndStartDate(userId, categoryId, monthStart)
        .map(this::toRecord);
  }

  @Override
  public List<BudgetRecord> findByUserAndMonth(UUID userId, java.time.LocalDate monthStart) {
    return budgetRepository.findByUserIdAndStartDate(userId, monthStart).stream()
        .map(this::toRecord)
        .toList();
  }

  @Override
  public BudgetRecord save(BudgetRecord budget) {
    BudgetEntity entity =
        budget.id() != null
            ? budgetRepository.findById(budget.id()).orElseGet(BudgetEntity::new)
            : new BudgetEntity();
    entity.setUserId(budget.userId());
    entity.setCategory(
        categoryRepository
            .findById(budget.categoryId())
            .orElseThrow(() -> new NotFoundException("Category not found")));
    entity.setAmount(budget.amount());
    entity.setPeriod(budget.period());
    entity.setStartDate(budget.startDate());
    entity.setEndDate(budget.endDate());
    entity.setCreatedAt(budget.createdAt());
    entity.setUpdatedAt(budget.updatedAt());
    return toRecord(budgetRepository.save(entity));
  }

  private BudgetRecord toRecord(BudgetEntity entity) {
    return new BudgetRecord(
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
