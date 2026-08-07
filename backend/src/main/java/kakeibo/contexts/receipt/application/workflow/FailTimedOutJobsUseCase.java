package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_ERROR;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Applies terminal failure state to uploads and OCR jobs that exceeded configured deadlines. */
@Component
@RequiredArgsConstructor
public class FailTimedOutJobsUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Evaluates upload, queue and processing deadlines against one UTC timestamp.
   *
   * @return the number of sessions or jobs transitioned to failure
   */
  @Transactional
  public int handle() {
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    int total = 0;
    java.util.List<ReceiptSession> expiredUploads =
        support.receiptSessions().findExpiredAwaitingUpload(now);
    for (ReceiptSession session : expiredUploads) {
      if (!STATUS_AWAITING_UPLOAD.equals(session.getReceiptStatus())) {
        continue;
      }
      session.setReceiptStatus(STATUS_FAILED);
      session.setProcessingStage(STAGE_ERROR);
      session.setRetryable(true);
      session.setErrorCode(ERROR_AWAITING_UPLOAD_TIMEOUT);
      session.setErrorMessage("Upload session expired");
      session.setCompletedAt(now);
      session.setLastStageUpdatedAt(now);
      session.setUpdatedAt(now);
      total++;
    }
    support.receiptSessions().saveAll(expiredUploads);

    java.util.List<ReceiptProcessingJob> queuedTimedOut =
        support
            .receiptJobs()
            .findQueuedTimedOut(now.minusMinutes(support.configuration().queuedTimeoutMinutes()));
    for (ReceiptProcessingJob job : queuedTimedOut) {
      support.markFailed(
          job.getReceipt(), job, STAGE_ERROR, ERROR_QUEUED_TIMEOUT, "Queued job timed out");
      total++;
    }

    java.util.List<ReceiptProcessingJob> runningTimedOut =
        support
            .receiptJobs()
            .findRunningTimedOut(
                now.minusMinutes(support.configuration().processingTimeoutMinutes()));
    for (ReceiptProcessingJob job : runningTimedOut) {
      support.markFailed(
          job.getReceipt(), job, STAGE_ERROR, ERROR_PROCESSING_TIMEOUT, "Processing timed out");
      total++;
    }
    return total;
  }
}
