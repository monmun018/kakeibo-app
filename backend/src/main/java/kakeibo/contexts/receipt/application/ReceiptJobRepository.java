package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;

/** Persists and claims Receipt processing attempts. */
public interface ReceiptJobRepository {
    /** Persists a processing attempt and returns its stored state. */
    ReceiptProcessingJob save(ReceiptProcessingJob job);

    /** Locks a processing attempt before asynchronous work starts or resumes. */
    Optional<ReceiptProcessingJob> findForUpdate(UUID jobId);

    /** Returns all attempts for a receipt in newest-first history order. */
    List<ReceiptProcessingJob> findAll(UUID receiptId);

    /** Returns attempts that still prevent a new retry from being scheduled. */
    List<ReceiptProcessingJob> findActive(UUID receiptId);

    /** Returns the highest allocated attempt number, or zero when no jobs exist. */
    int findMaxAttemptNo(UUID receiptId);

    /** Returns queued jobs whose queue wait exceeded the supplied cutoff. */
    List<ReceiptProcessingJob> findQueuedTimedOut(OffsetDateTime cutoff);

    /** Returns running jobs whose heartbeat exceeded the supplied cutoff. */
    List<ReceiptProcessingJob> findRunningTimedOut(OffsetDateTime cutoff);
}
