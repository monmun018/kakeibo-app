package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionDuplicateChecker;
import org.springframework.stereotype.Component;

/** Applies imported-write idempotency and statement duplicate checks against Ledger rows. */
@Component
public final class JpaImportedTransactionDuplicateChecker
        implements ImportedTransactionDuplicateChecker {
    private final TransactionJpaRepository transactions;

    /** Creates the duplicate checker over Ledger's transaction rows. */
    public JpaImportedTransactionDuplicateChecker(TransactionJpaRepository transactions) {
        this.transactions = transactions;
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasIdempotencyKey(UUID userId, String idempotencyKey) {
        return transactions.findByUserIdAndIdempotencyKey(userId, idempotencyKey).isPresent();
    }

    /** {@inheritDoc} */
    @Override
    public boolean existsDuplicate(
            UUID userId, UUID accountId, LocalDate txnDate, BigDecimal amount, String note) {
        return transactions.existsDuplicate(userId, accountId, txnDate, amount, note);
    }
}
