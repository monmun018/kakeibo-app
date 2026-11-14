package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Exposes Ledger's existing duplicate checks to imported-transaction command workflows. */
public interface ImportedTransactionDuplicateChecker {

    /** Reports whether a source commit key has already been accepted for the user. */
    boolean hasIdempotencyKey(UUID userId, String idempotencyKey);

    /** Applies the established statement-import duplicate heuristic to active Ledger entries. */
    boolean existsDuplicate(
            UUID userId, UUID accountId, LocalDate txnDate, BigDecimal amount, String note);
}
