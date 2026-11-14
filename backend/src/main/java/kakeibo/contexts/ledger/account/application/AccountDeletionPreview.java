package kakeibo.contexts.ledger.account.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;

/** Projection containing the full deletion preview analysis for a wallet. */
public record AccountDeletionPreview(
        UUID accountId,
        String accountName,
        Currency currency,
        BigDecimal currentBalance,
        long activeTransactionsCount,
        long softDeletedTransactionsCount,
        long directTransactionsCount,
        long transfersCount,
        long bankImportRulesCount,
        long csvImportSessionsCount,
        List<AffectedWalletSummary> affectedWallets,
        String previewRevision,
        List<String> eligiblePolicies,
        List<String> blockers) {

    /** Summary of counterpart wallet balance impact before and after deletion policies. */
    public record AffectedWalletSummary(
            UUID counterpartAccountId,
            String counterpartAccountName,
            Currency currency,
            BigDecimal currentBalance,
            int outgoingTransfersCount,
            int incomingTransfersCount,
            BigDecimal preserveCounterpartSimulatedBalance,
            BigDecimal deleteRelatedSimulatedBalance,
            boolean isArchived) {}

    /**
     * Generates a deterministic SHA-256 preview revision to guard against concurrent mutations.
     *
     * @param accountId target account identifier
     * @param balance current account balance
     * @param activeTransactionsCount number of active transactions
     * @param softDeletedTransactionsCount number of soft-deleted transactions
     * @param accountUpdatedAt last modification timestamp of the account
     * @param latestTransactionUpdatedAt last modification timestamp of involved transactions
     * @return lowercase hex-encoded SHA-256 digest
     */
    public static String calculateRevision(
            UUID accountId,
            BigDecimal balance,
            long activeTransactionsCount,
            long softDeletedTransactionsCount,
            OffsetDateTime accountUpdatedAt,
            OffsetDateTime latestTransactionUpdatedAt) {
        return calculateRevision(
                accountId,
                balance,
                activeTransactionsCount,
                softDeletedTransactionsCount,
                accountUpdatedAt,
                latestTransactionUpdatedAt,
                null);
    }

    /** Includes the canonical persisted affected-state fingerprint, not only aggregate counts. */
    public static String calculateRevision(
            UUID accountId,
            BigDecimal balance,
            long activeTransactionsCount,
            long softDeletedTransactionsCount,
            OffsetDateTime accountUpdatedAt,
            OffsetDateTime latestTransactionUpdatedAt,
            String stateRevision) {
        long accountEpochMs =
                accountUpdatedAt != null ? accountUpdatedAt.toInstant().toEpochMilli() : 0L;
        long txnEpochMs =
                latestTransactionUpdatedAt != null
                        ? latestTransactionUpdatedAt.toInstant().toEpochMilli()
                        : 0L;
        String balanceString = balance != null ? balance.stripTrailingZeros().toPlainString() : "0";
        String raw =
                accountId
                        + "|"
                        + balanceString
                        + "|"
                        + activeTransactionsCount
                        + "|"
                        + softDeletedTransactionsCount
                        + "|"
                        + accountEpochMs
                        + "|"
                        + txnEpochMs
                        + (stateRevision == null ? "" : "|" + stateRevision);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
