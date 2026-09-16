package kakeibo.contexts.ledger.category.infrastructure.persistence;

import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryUsage;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implements category transaction-usage checks against Ledger's JPA transaction store. */
@Component
public class JpaCategoryUsage implements CategoryUsage {
  private final TransactionJpaRepository transactions;

  /** Creates the JPA-backed category usage checker. */
  public JpaCategoryUsage(TransactionJpaRepository transactions) {
    this.transactions = transactions;
  }

  @Override
  @Transactional
  public void purgeSoftDeletedTransactions(UUID userId, UUID categoryId) {
    transactions.deleteSoftDeletedByUserIdAndCategoryId(userId, categoryId);
  }

  @Override
  public boolean hasTransactions(UUID userId, UUID categoryId) {
    return transactions
        .searchByUserWithFilters(
            userId,
            LocalDate.of(1970, 1, 1),
            LocalDate.now().plusYears(100),
            null,
            categoryId,
            null,
            null,
            PageRequest.of(0, 1))
        .hasContent();
  }
}
