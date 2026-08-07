package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_RETRY_NOT_ALLOWED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.RetryReceiptCommand;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.RetryReceiptResult;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Schedules a new durable processing attempt for an eligible failed receipt. */
@Component
@RequiredArgsConstructor
public class RetryReceiptUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Locks the receipt, reuses an already-active attempt for idempotency, or appends a new queued
   * job and outbox event when retry is allowed.
   */
  @Transactional
  public RetryReceiptResult handle(RetryReceiptCommand command) {
    ReceiptSession session =
        support
            .receiptSessions()
            .findOwnedForUpdate(command.receiptId(), command.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    List<ReceiptProcessingJob> activeJobs = support.receiptJobs().findActive(session.getId());
    if (!activeJobs.isEmpty()) {
      ReceiptProcessingJob active = activeJobs.get(0);
      return new RetryReceiptResult(
          session.getId(), STATUS_PROCESSING, STAGE_QUEUED, active.getId(), active.getAttemptNo());
    }
    if (!STATUS_FAILED.equals(session.getReceiptStatus())
        || !session.isRetryable()
        || session.getObjectKey() == null) {
      throw new ConflictException(ERROR_RETRY_NOT_ALLOWED);
    }

    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    session.setReceiptStatus(STATUS_PROCESSING);
    session.setProcessingStage(STAGE_QUEUED);
    session.setErrorCode(null);
    session.setErrorMessage(null);
    session.setRetryable(false);
    session.setCompletedAt(null);
    session.setLastStageUpdatedAt(now);
    session.setUpdatedAt(now);

    int nextAttempt =
        Optional.ofNullable(support.receiptJobs().findMaxAttemptNo(session.getId())).orElse(0) + 1;
    ReceiptProcessingJob job = new ReceiptProcessingJob();
    job.setReceipt(session);
    job.setJobStatus(JOB_QUEUED);
    job.setStage(STAGE_QUEUED);
    job.setAttemptNo(nextAttempt);
    job.setStageAttempt(1);
    job.setRetryable(false);
    job.setQueuedAt(now);
    job.setLastHeartbeatAt(now);
    job.setCreatedAt(now);
    job.setUpdatedAt(now);
    support.receiptJobs().save(job);
    support.receiptSessions().save(session);
    support.persistOutbox(job, session, now);
    return new RetryReceiptResult(
        session.getId(),
        session.getReceiptStatus(),
        session.getProcessingStage(),
        job.getId(),
        job.getAttemptNo());
  }
}
