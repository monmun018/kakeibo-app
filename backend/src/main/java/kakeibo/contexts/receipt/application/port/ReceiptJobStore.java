package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;

public interface ReceiptJobStore {
  ReceiptProcessingJob save(ReceiptProcessingJob job);

  Optional<ReceiptProcessingJob> findForUpdate(UUID jobId);

  List<ReceiptProcessingJob> findAll(UUID receiptId);

  List<ReceiptProcessingJob> findActive(UUID receiptId);

  int findMaxAttemptNo(UUID receiptId);

  List<ReceiptProcessingJob> findQueuedTimedOut(OffsetDateTime cutoff);

  List<ReceiptProcessingJob> findRunningTimedOut(OffsetDateTime cutoff);
}
