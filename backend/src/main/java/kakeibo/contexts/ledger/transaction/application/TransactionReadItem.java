package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository.TransactionSourceSummary;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

/** Carries one transaction read projection to delivery and reporting callers. */
public record TransactionReadItem(
        UUID transactionId,
        TransactionType type,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        UUID accountId,
        UUID toAccountId,
        UUID categoryId,
        String counterpartyName,
        String note,
        String postingStatus,
        TransactionSourceSummary source,
        String originKind,
        UUID originAccountId,
        String originAccountName,
        String originTransferDirection,
        UUID originOperationId,
        OffsetDateTime originConvertedAt) {

    /** Backward-compatible constructor before origin metadata existed. */
    public TransactionReadItem(
            UUID transactionId,
            TransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            String counterpartyName,
            String note,
            String postingStatus,
            TransactionSourceSummary source) {
        this(
                transactionId,
                type,
                amount,
                currency,
                txnDate,
                accountId,
                toAccountId,
                categoryId,
                counterpartyName,
                note,
                postingStatus,
                source,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /** Backward-compatible constructor before source and origin metadata existed. */
    public TransactionReadItem(
            UUID transactionId,
            TransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            String counterpartyName,
            String note,
            String postingStatus) {
        this(
                transactionId,
                type,
                amount,
                currency,
                txnDate,
                accountId,
                toAccountId,
                categoryId,
                counterpartyName,
                note,
                postingStatus,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }
}
