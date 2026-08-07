package kakeibo.contexts.ledger.transaction.application.port;

import java.util.Map;
import java.util.UUID;
import kakeibo.sharedkernel.domain.CategoryType;

public interface TransactionCategoryPort {

  OwnedCategory requireOwned(UUID userId, UUID categoryId);

  Map<UUID, String> namesByUser(UUID userId);

  record OwnedCategory(UUID id, CategoryType type) {}
}
