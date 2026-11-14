package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;

/** Port interface for persisting and loading {@link ReceiptRun} execution state. */
public interface ReceiptRunRepository {
    Optional<ReceiptRun> findById(UUID id);

    Optional<ReceiptRun> findByIdForUpdate(UUID id);

    List<ReceiptRun> findByReceiptIdOrderByAttemptDesc(UUID receiptId);

    List<ReceiptRun> findExpiredLeases(ReceiptRunState state, OffsetDateTime now);

    ReceiptRun save(ReceiptRun run);

    /**
     * Atomically claims an unexpired or unassigned run lease for the active run of a processing
     * receipt.
     */
    boolean tryClaimActiveRun(UUID receiptId, UUID expectedRunId, String leaseToken);

    /**
     * Atomically extends the lease duration of the currently active running run if the lease token
     * matches and has not yet expired.
     */
    boolean extendActiveRunLease(UUID receiptId, String leaseToken);

    /**
     * Atomically updates the execution stage of an active running run under lease fence without
     * altering lease expiration timestamps.
     */
    boolean updateActiveRunStage(
            UUID receiptId, UUID runId, String leaseToken, ReceiptRunStage stage);

    /**
     * Acquires a pessimistic row lock across a receipt and its currently active run for lease-fenced
     * completion or failure transitions.
     */
    Optional<LockedReceiptActiveRun> lockReceiptWithActiveRun(UUID receiptId);

    /** Locked snapshot of a receipt and its active run acquired via {@code FOR UPDATE}. */
    record LockedReceiptActiveRun(
            UUID receiptId,
            UUID ownerId,
            String receiptState,
            UUID activeRunId,
            long receiptVersion,
            UUID runId,
            String runState,
            String leaseToken,
            OffsetDateTime leaseExpiresAt) {}
}
