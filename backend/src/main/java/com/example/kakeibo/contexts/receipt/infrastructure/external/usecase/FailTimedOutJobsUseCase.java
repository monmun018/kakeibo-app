package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_ERROR;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_FAILED;

import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class FailTimedOutJobsUseCase {

    private final ReceiptOcrUseCaseSupport support;

    @Transactional
    public int handle() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int total = 0;
        java.util.List<ReceiptSessionEntity> expiredUploads = support.receiptSessionRepository().findExpiredAwaitingUpload(now);
        for (ReceiptSessionEntity session : expiredUploads) {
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
        support.receiptSessionRepository().saveAll(expiredUploads);

        java.util.List<ReceiptProcessingJobEntity> queuedTimedOut = support.receiptProcessingJobRepository().findQueuedTimedOut(
                now.minusMinutes(support.properties().getQueuedTimeoutMinutes()));
        for (ReceiptProcessingJobEntity job : queuedTimedOut) {
            support.markFailed(job.getReceipt(), job, STAGE_ERROR, ERROR_QUEUED_TIMEOUT, "Queued job timed out");
            total++;
        }

        java.util.List<ReceiptProcessingJobEntity> runningTimedOut = support.receiptProcessingJobRepository().findRunningTimedOut(
                now.minusMinutes(support.properties().getProcessingTimeoutMinutes()));
        for (ReceiptProcessingJobEntity job : runningTimedOut) {
            support.markFailed(job.getReceipt(), job, STAGE_ERROR, ERROR_PROCESSING_TIMEOUT, "Processing timed out");
            total++;
        }
        return total;
    }
}
