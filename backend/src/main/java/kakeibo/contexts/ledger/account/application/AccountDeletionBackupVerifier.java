package kakeibo.contexts.ledger.account.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Verifies that an acknowledged backup still protects the wallet about to be deleted. */
public interface AccountDeletionBackupVerifier {
    /** Rejects unavailable, foreign, expired, incomplete or stale backups before ledger mutation. */
    void requireUsableBackup(UUID userId, UUID accountId, UUID jobId, OffsetDateTime now);
}
