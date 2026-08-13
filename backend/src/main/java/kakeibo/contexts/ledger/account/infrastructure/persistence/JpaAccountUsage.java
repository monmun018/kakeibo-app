package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountUsage;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implements account transaction-usage and cleanup operations against Ledger's JPA store. */
@Component
public final class JpaAccountUsage implements AccountUsage {
  private final TransactionJpaRepository transactions;

  /** Creates the JPA-backed account usage boundary. */
  public JpaAccountUsage(TransactionJpaRepository transactions) {
    this.transactions = transactions;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasTransactions(UUID userId, UUID accountId) {
    return transactions.existsActiveByUserIdAndAccountId(userId, accountId);
  }

  @Override
  @Transactional
  public long purgeSoftDeletedTransactions(UUID userId, UUID accountId) {
    return transactions.deleteSoftDeletedByUserIdAndAccountId(userId, accountId);
  }
}
