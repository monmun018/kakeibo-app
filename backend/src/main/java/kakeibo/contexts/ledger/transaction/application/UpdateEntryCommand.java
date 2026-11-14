package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

/** Application command requesting an idempotent update to an existing ledger transaction. */
public record UpdateEntryCommand(
        UUID userId,
        String commandKey,
        UUID transactionId,
        UUID accountId,
        UUID toAccountId,
        UUID categoryId,
        TransactionType entryType,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        String note,
        boolean confirmSourceUnlock) {

    /** Compatibility constructor that leaves {@code confirmSourceUnlock} disabled ({@code false}). */
    public UpdateEntryCommand(
            UUID userId,
            String commandKey,
            UUID transactionId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            TransactionType entryType,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String note) {
        this(
                userId,
                commandKey,
                transactionId,
                accountId,
                toAccountId,
                categoryId,
                entryType,
                amount,
                currency,
                txnDate,
                note,
                false);
    }
}
