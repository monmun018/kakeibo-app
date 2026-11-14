package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;

/**
 * Application command requesting an idempotent balance transfer between two accounts owned by the
 * user, optionally attaching external source provenance atomically in the transfer transaction.
 */
public record RecordTransferCommand(
        UUID userId,
        String commandKey,
        UUID fromAccountId,
        UUID toAccountId,
        BigDecimal amount,
        LocalDate txnDate,
        String note,
        TransactionSource source) {

    /** Creates a manual transfer command without external import source provenance. */
    public RecordTransferCommand(
            UUID userId,
            String commandKey,
            UUID fromAccountId,
            UUID toAccountId,
            BigDecimal amount,
            LocalDate txnDate,
            String note) {
        this(userId, commandKey, fromAccountId, toAccountId, amount, txnDate, note, null);
    }
}
