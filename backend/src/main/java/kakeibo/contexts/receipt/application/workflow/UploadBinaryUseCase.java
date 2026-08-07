package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_EMPTY_FILE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_FILE_METADATA_MISMATCH;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_UPLOAD_SESSION_EXPIRED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UploadBinaryCommand;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UploadBinaryResult;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Accepts binary content for a registered receipt and schedules its first OCR attempt. */
@Component
@RequiredArgsConstructor
public class UploadBinaryUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Locks the upload session, verifies declared metadata against sniffed content, stores the file,
   * and atomically appends the initial queued job and outbox event.
   */
  @Transactional
  public UploadBinaryResult handle(UploadBinaryCommand command) {
    ReceiptSession session =
        support
            .receiptSessions()
            .findOwnedForUpdate(command.receiptId(), command.userId())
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
                session.getUserId(), session.getId(), session.getOriginalFileName());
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

    return new UploadBinaryResult(
        session.getId(),
        session.getReceiptStatus(),
        session.getProcessingStage(),
        session.getUploadedAt());
  }
}
