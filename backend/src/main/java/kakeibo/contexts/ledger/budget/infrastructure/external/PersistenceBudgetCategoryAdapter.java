package kakeibo.contexts.ledger.budget.infrastructure.external;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.application.port.BudgetCategoryPort;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryRepository;
import org.springframework.stereotype.Component;

@Component
public class PersistenceBudgetCategoryAdapter implements BudgetCategoryPort {

  private final CategoryRepository categoryRepository;

  public PersistenceBudgetCategoryAdapter(CategoryRepository categoryRepository) {
    this.categoryRepository = categoryRepository;
  }

  @Override
  public Optional<OwnedCategory> findOwned(UUID userId, UUID categoryId) {
    return categoryRepository
        .findById(categoryId)
        .filter(category -> category.getUserId().equals(userId))
        .map(category -> new OwnedCategory(category.getId(), category.getName()));
  }
}
