package kakeibo.contexts.ledger.transaction.infrastructure.external;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionCategoryAdapter implements TransactionCategoryPort {

  private final CategoryRepository categoryRepository;

  public PersistenceTransactionCategoryAdapter(CategoryRepository categoryRepository) {
    this.categoryRepository = categoryRepository;
  }

  @Override
  public OwnedCategory requireOwned(UUID userId, UUID categoryId) {
    return categoryRepository
        .findById(categoryId)
        .filter(category -> category.getUserId().equals(userId))
        .map(category -> new OwnedCategory(category.getId(), CategoryType.of(category.getType())))
        .orElseThrow(() -> new NotFoundException("Category not found"));
  }

  @Override
  public Map<UUID, String> namesByUser(UUID userId) {
    return categoryRepository.findByUserIdOrderBySortOrderAscNameAsc(userId).stream()
        .collect(Collectors.toMap(category -> category.getId(), category -> category.getName()));
  }
}
