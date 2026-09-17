package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.TransactionCategoryUsage;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implements transaction usage checks against Ledger's transaction persistence model. */
@Component
public class JpaTransactionCategoryUsage implements TransactionCategoryUsage {
  private final TransactionJpaRepository transactions;

  /** Creates the JPA-backed transaction usage capability. */
  public JpaTransactionCategoryUsage(TransactionJpaRepository transactions) {
    this.transactions = transactions;
  }

  @Override
  @Transactional
  public void purgeSoftDeletedForCategory(UUID userId, UUID categoryId) {
    transactions.deleteSoftDeletedByUserIdAndCategoryId(userId, categoryId);
  }

  @Override
  public boolean hasActiveTransactionsForCategory(UUID userId, UUID categoryId) {
    return transactions.existsActiveByUserIdAndCategoryId(userId, categoryId);
  }
}
