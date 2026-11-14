package kakeibo.contexts.ledger.transaction.application;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/** Exposes transaction lifecycle checks needed by the Ledger category feature. */
public interface TransactionCategoryUsage {

    /** Permanently removes soft-deleted transactions that reference a category. */
    void purgeSoftDeletedForCategory(UUID userId, UUID categoryId);

    /** Reports whether active transactions still reference a category. */
    boolean hasActiveTransactionsForCategory(UUID userId, UUID categoryId);

    /**
     * Returns distinct calendar months containing active, reporting-visible transactions that
     * reference a category.
     */
    default Set<YearMonth> findActiveTransactionMonthsForCategory(UUID userId, UUID categoryId) {
        return Set.of();
    }
}
