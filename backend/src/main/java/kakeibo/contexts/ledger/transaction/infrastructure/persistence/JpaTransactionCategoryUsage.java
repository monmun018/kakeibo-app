package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import java.util.TreeSet;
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

    @Override
    @Transactional(readOnly = true)
    public Set<YearMonth> findActiveTransactionMonthsForCategory(UUID userId, UUID categoryId) {
        if (userId == null || categoryId == null) {
            return Set.of();
        }
        Set<YearMonth> months = new TreeSet<>();
        for (LocalDate txnDate :
                transactions.findActiveReportingTxnDatesByUserIdAndCategoryId(userId, categoryId)) {
            if (txnDate != null) {
                months.add(YearMonth.from(txnDate));
            }
        }
        return Set.copyOf(months);
    }
}
