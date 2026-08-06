package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_EMPTY_FILE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_FILE_METADATA_MISMATCH;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_UPLOAD_SESSION_EXPIRED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_PROCESSING;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UploadBinaryCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UploadBinaryResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class UploadBinaryUseCase {

  private final ReceiptOcrUseCaseSupport support;

  @Transactional
  public UploadBinaryResult handle(UploadBinaryCommand command) {
    ReceiptSessionEntity session =
        support
            .receiptSessionRepository()
            .findForUpdate(command.receiptId(), command.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    if (!STATUS_AWAITING_UPLOAD.equals(session.getReceiptStatus())) {
      throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
    }
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    if (session.getAwaitingUploadExpiresAt() != null
        && !now.isBefore(session.getAwaitingUploadExpiresAt())) {
      throw new ConflictException(ERROR_UPLOAD_SESSION_EXPIRED);
    }

    byte[] bytes = command.bytes();
    if (bytes == null || bytes.length == 0) {
      throw new IllegalArgumentException(ERROR_EMPTY_FILE);
    }
    support.validateDeclaredFile(command.contentType(), bytes.length);

    String actualContentType =
        support.sniffContentType(bytes, command.fileName(), command.contentType());
    if (!support
            .normalizeFileName(command.fileName())
            .equals(support.normalizeFileName(session.getOriginalFileName()))
        || !support
            .normalizeContentType(actualContentType)
            .equals(support.normalizeContentType(session.getOriginalContentType()))
        || bytes.length != session.getOriginalSizeBytes()) {
      throw new ConflictException(ERROR_FILE_METADATA_MISMATCH);
    }

    String objectKey =
        support
            .objectStorage()
            .buildOriginalObjectKey(
                session.getUser().getId(), session.getId(), session.getOriginalFileName());
    support.objectStorage().write(objectKey, bytes);

    session.setObjectKey(objectKey);
    session.setReceiptStatus(STATUS_PROCESSING);
    session.setProcessingStage(STAGE_QUEUED);
    session.setUploadedAt(now);
    session.setLastStageUpdatedAt(now);
    session.setUpdatedAt(now);
    session.setErrorCode(null);
    session.setErrorMessage(null);
    session.setRetryable(false);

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

    return new UploadBinaryResult(
        session.getId(),
        session.getReceiptStatus(),
        session.getProcessingStage(),
        session.getUploadedAt());
  }
}
