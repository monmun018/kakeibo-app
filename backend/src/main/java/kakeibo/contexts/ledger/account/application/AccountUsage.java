package kakeibo.contexts.ledger.account.application;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Supplies transaction-usage checks and safe deletion mechanics required by account rules. */
public interface AccountUsage {
    /** Reports whether active Ledger transactions still reference an account. */
    boolean hasTransactions(UUID userId, UUID accountId);

    /** Permanently removes soft-deleted transactions before account deletion is evaluated. */
    long purgeSoftDeletedTransactions(UUID userId, UUID accountId);

    /**
     * Finds original source namespaces retained by converted records, including soft-deleted rows.
     */
    Set<UUID> findOriginAccountIds(UUID userId, UUID accountId);

    /**
     * Finds the counterpart account IDs involved in active transfers with the targeted account.
     *
     * @param userId owner of the account
     * @param accountId target account identifier
     * @return set of counterpart account identifiers
     */
    Set<UUID> findCounterpartAccountIds(UUID userId, UUID accountId);

    /**
     * Executes safe-deletion transfer processing (converting or deleting transfers and purging direct
     * transactions) under the specified policy.
     *
     * @param userId owner of the account
     * @param accountId target account identifier
     * @param accountName target account snapshot name
     * @param policy transfer policy (PRESERVE_COUNTERPART, DELETE_RELATED, NONE)
     * @param operationId safe deletion operation identifier
     * @param now timestamp for operation and conversion
     * @return the outcome containing counts and affected months
     */
    SafeDeletionTransactionOutcome processSafeDeletionTransactions(
            UUID userId,
            UUID accountId,
            String accountName,
            String policy,
            UUID operationId,
            OffsetDateTime now);

    /**
     * Encapsulates the execution outcome of safe-deletion transaction conversion and purging.
     *
     * @param convertedTransfersCount count of transfers converted to single-sided entries
     * @param deletedTransfersCount count of transfers deleted
     * @param purgedDirectTransactionsCount count of direct transactions permanently removed
     * @param affectedCounterpartAccountIds sorted list of affected counterpart account IDs
     * @param affectedMonths calendar months whose snapshots require rebuilding
     */
    record SafeDeletionTransactionOutcome(
            long convertedTransfersCount,
            long deletedTransfersCount,
            long purgedDirectTransactionsCount,
            List<UUID> affectedCounterpartAccountIds,
            Set<YearMonth> affectedMonths) {}
}
