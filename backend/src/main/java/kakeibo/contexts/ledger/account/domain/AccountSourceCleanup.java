package kakeibo.contexts.ledger.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.platform.id.UuidGenerator;

/**
 * Domain entity tracking durable post-commit cleanup of raw source documents after permanent
 * account deletion.
 *
 * @param id unique identifier of the cleanup task
 * @param userId user owning the deleted account
 * @param accountId identifier of the permanently deleted account
 * @param status current lifecycle status of the cleanup job
 * @param createdAt timestamp when the cleanup record was created
 * @param completedAt timestamp when the cleanup successfully finished
 */
public record AccountSourceCleanup(
        UUID id,
        UUID userId,
        UUID accountId,
        AccountSourceCleanupStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime completedAt) {

    /** Creates a new pending cleanup task for the specified account. */
    public static AccountSourceCleanup pending(UUID userId, UUID accountId) {
        return new AccountSourceCleanup(
                UuidGenerator.nextUuid(),
                userId,
                accountId,
                AccountSourceCleanupStatus.PENDING,
                OffsetDateTime.now(),
                null);
    }

    /** Returns true when the cleanup task is still awaiting execution or retry. */
    public boolean isPending() {
        return status == AccountSourceCleanupStatus.PENDING;
    }

    /** Marks the cleanup task as completed with the specified completion timestamp. */
    public AccountSourceCleanup markCompleted(OffsetDateTime completedAt) {
        return new AccountSourceCleanup(
                id, userId, accountId, AccountSourceCleanupStatus.COMPLETED, createdAt, completedAt);
    }

    /** Marks the cleanup task as failed. */
    public AccountSourceCleanup markFailed() {
        return new AccountSourceCleanup(
                id, userId, accountId, AccountSourceCleanupStatus.FAILED, createdAt, completedAt);
    }
}
