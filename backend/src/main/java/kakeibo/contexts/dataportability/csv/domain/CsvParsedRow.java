package kakeibo.contexts.dataportability.csv.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

/** Represents the normalized outcome of parsing a single CSV row through a preset adapter. */
public record CsvParsedRow(
        int rowNumber,
        Outcome outcome,
        LocalDate txnDate,
        String sourceTimestamp,
        BigDecimal amount,
        TransactionType type,
        Currency currency,
        String sourceAccountRef,
        String sourceAccountLabel,
        AccountCreationHint accountCreationHint,
        String toAccountRef,
        String categoryRef,
        String counterparty,
        String note,
        String provider,
        String providerTransactionId,
        String dedupeKey,
        String reasonCode,
        String rawLine) {

    /** Normalized row-level outcomes produced by a preset adapter. */
    public enum Outcome {
        CANDIDATE,
        FILTERED,
        INVALID
    }

    /** Metadata guiding optional auto-creation of a recognized source account. */
    public record AccountCreationHint(
            boolean autoCreatable,
            AccountType accountType,
            AccountProvider accountProvider,
            String suggestedName,
            boolean combinedSource) {

        /** Indicates a source reference that requires explicit user account mapping. */
        public static AccountCreationHint explicitOnly(boolean combinedSource) {
            return new AccountCreationHint(false, null, null, null, combinedSource);
        }

        /** Indicates a recognized single source eligible for auto-creation when enabled. */
        public static AccountCreationHint autoCreatable(
                AccountType accountType, AccountProvider accountProvider, String suggestedName) {
            return new AccountCreationHint(true, accountType, accountProvider, suggestedName, false);
        }
    }

    /** Creates an accepted candidate row ready for duplicate/reference checks and Ledger write. */
    public static CsvParsedRow candidate(
            int rowNumber,
            LocalDate txnDate,
            String sourceTimestamp,
            BigDecimal amount,
            TransactionType type,
            Currency currency,
            String sourceAccountRef,
            String sourceAccountLabel,
            AccountCreationHint accountCreationHint,
            String toAccountRef,
            String categoryRef,
            String counterparty,
            String note,
            String provider,
            String providerTransactionId,
            String dedupeKey,
            String rawLine) {
        return new CsvParsedRow(
                rowNumber,
                Outcome.CANDIDATE,
                txnDate,
                sourceTimestamp,
                amount,
                type,
                currency,
                sourceAccountRef,
                sourceAccountLabel,
                accountCreationHint,
                toAccountRef,
                categoryRef,
                counterparty,
                note,
                provider,
                providerTransactionId,
                dedupeKey,
                null,
                rawLine);
    }

    /** Creates a row filtered out intentionally by preset business rules. */
    public static CsvParsedRow filtered(int rowNumber, String reasonCode, String rawLine) {
        return new CsvParsedRow(
                rowNumber,
                Outcome.FILTERED,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                reasonCode,
                rawLine);
    }

    /** Creates a row rejected due to source data or validation failure. */
    public static CsvParsedRow invalid(
            int rowNumber,
            LocalDate txnDate,
            BigDecimal amount,
            TransactionType type,
            String sourceAccountLabel,
            String toAccountRef,
            String categoryRef,
            String note,
            String reasonCode,
            String rawLine) {
        return new CsvParsedRow(
                rowNumber,
                Outcome.INVALID,
                txnDate,
                null,
                amount,
                type,
                null,
                null,
                sourceAccountLabel,
                null,
                toAccountRef,
                categoryRef,
                null,
                note,
                null,
                null,
                null,
                reasonCode,
                rawLine);
    }
}
