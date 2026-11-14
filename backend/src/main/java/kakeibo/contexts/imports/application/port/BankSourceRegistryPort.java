package kakeibo.contexts.imports.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Port for immutable raw source document storage, atomic deduplication, and lease reservation. */
public interface BankSourceRegistryPort {

    record SourceReservationItem(
            String sourceDocumentId, String sourceRowHash, Map<String, Object> payload) {}

    record DuplicateCheckResult(Map<String, String> documentStatus) {}

    record BatchReservationResult(
            List<String> reserved, List<String> committedDuplicates, List<String> busyConflicts) {}

    record StaleReconciliationResult(int recoveredCount, int releasedCount, int mismatchCount) {}

    @FunctionalInterface
    interface LedgerTransactionLookup {
        Optional<UUID> findTransactionIdBySourceDocRef(String sourceDocRef);
    }

    /**
     * Checks deduplication and reservation status for candidate document IDs without writing
     * reservations.
     */
    DuplicateCheckResult checkDuplicates(
            UUID userId, UUID accountId, short providerCode, List<String> sourceDocumentIds);

    /**
     * Atomically reserves a batch of source documents for a specific commit command owner. If a
     * document is already reserved by the same owner, it remains reserved (idempotent retry). If a
     * document is reserved by another owner with active lease, it is reported as a busy conflict. If
     * a document is already COMMITTED, it is reported as a committed duplicate.
     */
    BatchReservationResult reserveBatch(
            UUID userId,
            UUID accountId,
            short providerCode,
            String reservationOwner,
            List<SourceReservationItem> items);

    /**
     * Renews the lease only when every requested document is still reserved by the specified owner.
     *
     * @return {@code true} when the owner retained the complete batch
     */
    boolean renewBatch(String reservationOwner, List<String> sourceDocumentIds);

    /**
     * Finalizes documents reserved by the specified owner to COMMITTED state with assigned
     * transaction IDs.
     */
    int finalizeBatch(String reservationOwner, Map<String, UUID> sourceDocIdToTxIdMap);

    /** Releases reservations held by the specified owner by marking them FAILED. */
    void releaseBatch(String reservationOwner);

    /** Loads the immutable raw payload of a committed source document for transaction reset. */
    Optional<Map<String, Object>> loadSourcePayload(
            UUID userId, UUID accountId, short providerCode, String sourceDocumentId);

    /** Purges source documents for a deleted user. */
    void purgeByUserId(UUID userId);

    /**
     * Snapshots deletable terminal documents as ID-to-opaque-version tokens. Active reservations are
     * excluded so clean restore cannot race an in-flight import.
     */
    Map<String, String> findSourceDocumentVersionsByUserId(UUID userId);

    /** Purges only documents whose creation version and lifecycle state still match the snapshot. */
    void purgeSourceDocumentVersions(UUID userId, Map<String, String> sourceDocumentVersions);

    /** Purges source documents for a deleted account. */
    default void purgeByAccountId(UUID userId, UUID accountId) {
        purgeByAccountId(userId, accountId, java.util.Set.of());
    }

    /** Purges deleted-wallet sources except documents referenced by surviving ledger records. */
    void purgeByAccountId(UUID userId, UUID accountId, java.util.Set<String> retainedReferences);

    /** Reconciles expired reservations using ledger state lookup. */
    StaleReconciliationResult reconcileStaleReservations(
            Instant cutoff, LedgerTransactionLookup lookup);
}
