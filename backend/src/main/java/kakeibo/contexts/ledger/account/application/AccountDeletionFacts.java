package kakeibo.contexts.ledger.account.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Facts required to evaluate account deletion preview and safe deletion policies. */
public record AccountDeletionFacts(
        UUID accountId,
        long activeTransactionsCount,
        long softDeletedTransactionsCount,
        long directTransactionsCount,
        long transfersCount,
        long bankImportRulesCount,
        long csvImportSessionsCount,
        List<CounterpartTransferFact> counterpartTransfers,
        OffsetDateTime latestTransactionUpdatedAt,
        String stateRevision) {
    /** Constructs aggregate-only facts for callers without persistence snapshot details. */
    public AccountDeletionFacts(
            UUID accountId,
            long activeTransactionsCount,
            long softDeletedTransactionsCount,
            long directTransactionsCount,
            long transfersCount,
            long bankImportRulesCount,
            long csvImportSessionsCount,
            List<CounterpartTransferFact> counterpartTransfers,
            OffsetDateTime latestTransactionUpdatedAt) {
        this(
                accountId,
                activeTransactionsCount,
                softDeletedTransactionsCount,
                directTransactionsCount,
                transfersCount,
                bankImportRulesCount,
                csvImportSessionsCount,
                counterpartTransfers,
                latestTransactionUpdatedAt,
                null);
    }

    /** Summary of transfers between the target account and one counterpart wallet. */
    public record CounterpartTransferFact(
            UUID counterpartAccountId,
            int outgoingCount,
            BigDecimal outgoingAmount,
            int incomingCount,
            BigDecimal incomingAmount) {}
}
