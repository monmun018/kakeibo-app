package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_RETRY_NOT_ALLOWED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_PROCESSING;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RetryReceiptCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RetryReceiptResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class RetryReceiptUseCase {

  private final ReceiptOcrUseCaseSupport support;

  @Transactional
  public RetryReceiptResult handle(RetryReceiptCommand command) {
    ReceiptSessionEntity session =
        support
            .receiptSessionRepository()
            .findForUpdate(command.receiptId(), command.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    List<ReceiptProcessingJobEntity> activeJobs =
        support.receiptProcessingJobRepository().findActiveByReceiptId(session.getId());
    if (!activeJobs.isEmpty()) {
      ReceiptProcessingJobEntity active = activeJobs.get(0);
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
        Optional.ofNullable(
                    support.receiptProcessingJobRepository().findMaxAttemptNo(session.getId()))
                .orElse(0)
            + 1;
    ReceiptProcessingJobEntity job = new ReceiptProcessingJobEntity();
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
    support.receiptProcessingJobRepository().save(job);
    support.receiptSessionRepository().save(session);
    support.persistOutbox(job, session, now);
    return new RetryReceiptResult(
        session.getId(),
        session.getReceiptStatus(),
        session.getProcessingStage(),
        job.getId(),
        job.getAttemptNo());
  }
}
