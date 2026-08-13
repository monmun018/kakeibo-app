package kakeibo.contexts.ledger.category.application;

import java.util.UUID;

/** Supplies transaction-usage checks required before deleting a category. */
public interface CategoryUsage {
  /** Applies the existing soft-deleted transaction retention policy before deletion checks. */
  void purgeSoftDeletedTransactions(UUID userId, UUID categoryId);

  /** Reports whether active transactions still reference a category. */
  boolean hasTransactions(UUID userId, UUID categoryId);
}
