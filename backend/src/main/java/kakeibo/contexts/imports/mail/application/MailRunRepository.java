package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import kakeibo.contexts.imports.mail.domain.run.MailImportRun;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;

/** Persistence boundary for fenced run ownership and state transitions. */
public interface MailRunRepository {
    /** Finds the active run coalescing target for a user, if one exists. */
    Optional<UUID> findActiveRunId(UUID userId);

    /** Creates a queued run from the user's current setup-ready connection. */
    UUID createQueuedRun(UUID userId, MailImportRange range, OffsetDateTime now);

    /** Claims an eligible run slice or returns empty when another worker owns it. */
    Optional<ClaimedRunSlice> claimSlice(
            UUID runId, UUID workerId, OffsetDateTime now, OffsetDateTime leaseUntil);

    /** Persists a retryable failure and releases the current lease in a new transaction. */
    boolean failRetryablyAndReleaseLeaseInNewTransaction(
            ClaimedRunSlice slice,
            int attemptCount,
            OffsetDateTime nextAttemptAt,
            FailureClass failureClass);

    /** Completes a fenced slice and appends any continuation atomically in a new transaction. */
    boolean completeAndAppendContinuationInNewTransaction(
            ClaimedRunSlice slice, String nextPageToken, RunStatus status, OffsetDateTime now);

    /** Atomically queues an eligible retry and returns its refreshed run state. */
    Optional<MailImportRun> claimEligibleRetryAndAppendInNewTransaction(
            UUID runId, OffsetDateTime now);

    /** Extends a still-owned lease without changing its fence generation. */
    boolean renewLeaseInNewTransaction(
            ClaimedRunSlice slice, OffsetDateTime now, OffsetDateTime leaseUntil);
}
