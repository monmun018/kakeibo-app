package kakeibo.contexts.ledger.account.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** Application port for persisting and reading account deletion operations. */
public interface AccountDeletionOperationRepository {
    /** Retrieves a deletion operation by operation ID and user ownership. */
    Optional<AccountDeletionOperationResult> findByIdAndUserId(UUID id, UUID userId);

    /** Retrieves a deletion operation receipt by user ID and idempotency key for replay detection. */
    Optional<PersistedOperationReceipt> findByUserIdAndIdempotencyKey(
            UUID userId, String idempotencyKey);

    /** Saves an executed deletion operation receipt. */
    void save(
            UUID operationId,
            UUID userId,
            UUID accountId,
            String idempotencyKey,
            String requestHash,
            String previewRevision,
            String transferPolicy,
            UUID backupJobId,
            OffsetDateTime backupAcknowledgedAt,
            OffsetDateTime backupSkippedAt,
            AccountDeletionOperationResult result);

    /** Intermediate receipt record holding idempotency verification facts and outcome. */
    record PersistedOperationReceipt(
            UUID operationId,
            UUID userId,
            UUID accountId,
            String idempotencyKey,
            String requestHash,
            String transferPolicy,
            AccountDeletionOperationResult result) {}
}
