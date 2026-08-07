package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;

/**
 * Persists and claims receipt-processing attempts without exposing job entities or repositories.
 */
public interface ReceiptJobStore {
  /** Persists the current processing attempt and returns its stored state. */
  ReceiptProcessingJob save(ReceiptProcessingJob job);

  /** Locks a job before an asynchronous consumer starts or resumes its state machine. */
  Optional<ReceiptProcessingJob> findForUpdate(UUID jobId);

  /** Returns every processing attempt for a receipt in persistence-defined history order. */
  List<ReceiptProcessingJob> findAll(UUID receiptId);

  /** Returns attempts whose state still prevents a new retry from being scheduled. */
  List<ReceiptProcessingJob> findActive(UUID receiptId);

  /** Returns the highest allocated attempt number, or zero when the receipt has no jobs. */
  int findMaxAttemptNo(UUID receiptId);

  /** Returns queued jobs whose queue wait exceeded the supplied cutoff. */
  List<ReceiptProcessingJob> findQueuedTimedOut(OffsetDateTime cutoff);

  /** Returns running jobs whose heartbeat exceeded the supplied cutoff. */
  List<ReceiptProcessingJob> findRunningTimedOut(OffsetDateTime cutoff);
}
