package kakeibo.contexts.ledger.budget.application.port;

import java.util.Optional;
import java.util.UUID;

public interface BudgetCategoryPort {

  Optional<OwnedCategory> findOwned(UUID userId, UUID categoryId);

  record OwnedCategory(UUID id, String name) {}
}
