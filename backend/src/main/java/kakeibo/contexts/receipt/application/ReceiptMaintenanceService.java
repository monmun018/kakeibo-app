package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_ERROR;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owns Receipt retention cleanup and processing-timeout maintenance policies. */
@Service
@RequiredArgsConstructor
public class ReceiptMaintenanceService {

    private final ReceiptSessionRepository receiptSessions;
    private final ReceiptJobRepository receiptJobs;
    private final ReceiptDraftRepository receiptDrafts;
    private final ReceiptObjectStoragePort objectStorage;
    private final ReceiptProcessingPolicy configuration;
    private final ReceiptMetricsPort metrics;

    /** Deletes retained raw audit payloads older than the supplied cutoff. */
    @Transactional
    public int cleanupRawPayloads(OffsetDateTime cutoff) {
        List<ReceiptDraft> drafts = receiptDrafts.findWithRawPayloadsBefore(cutoff);
        for (ReceiptDraft draft : drafts) {
            objectStorage.delete(draft.getRawOcrTextRef());
            objectStorage.delete(draft.getRawAiOutputRef());
            draft.setRawOcrTextRef(null);
            draft.setRawAiOutputRef(null);
            draft.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        receiptDrafts.saveAll(drafts);
        return drafts.size();
    }

    /** Fails upload and processing work whose configured deadlines have elapsed. */
    @Transactional
    public int failTimedOutJobs() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int total = failExpiredUploads(now);
        for (ReceiptProcessingJob job :
                receiptJobs.findQueuedTimedOut(now.minusMinutes(configuration.queuedTimeoutMinutes()))) {
            markFailed(job, ERROR_QUEUED_TIMEOUT, "Queued job timed out", now);
            total++;
        }
        for (ReceiptProcessingJob job :
                receiptJobs.findRunningTimedOut(
                        now.minusMinutes(configuration.processingTimeoutMinutes()))) {
            markFailed(job, ERROR_PROCESSING_TIMEOUT, "Processing timed out", now);
            total++;
        }
        return total;
    }

    /**
     * Transitions every still-awaiting expired upload to its terminal retryable failure state and
     * returns the number of actual state changes.
     */
    private int failExpiredUploads(OffsetDateTime now) {
        List<ReceiptSession> expired = receiptSessions.findExpiredAwaitingUpload(now);
        int transitioned = 0;
        for (ReceiptSession session : expired) {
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
            transitioned++;
        }
        receiptSessions.saveAll(expired);
        return transitioned;
    }

    /** Keeps the timed-out session and processing job in the same terminal failure state. */
    private void markFailed(
            ReceiptProcessingJob job, String errorCode, String message, OffsetDateTime now) {
        ReceiptSession session = job.getReceipt();
        metrics.recordFailure(STAGE_ERROR, errorCode);
        session.setReceiptStatus(STATUS_FAILED);
        session.setProcessingStage(STAGE_ERROR);
        session.setErrorCode(errorCode);
        session.setErrorMessage(message);
        session.setRetryable(isRetryableError(errorCode));
        session.setCompletedAt(now);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
        receiptSessions.save(session);
        job.setJobStatus(JOB_FAILED);
        job.setStage(STAGE_ERROR);
        job.setErrorCode(errorCode);
        job.setErrorMessage(message);
        job.setRetryable(isRetryableError(errorCode));
        job.setFinishedAt(now);
        job.setLastHeartbeatAt(now);
        job.setUpdatedAt(now);
        receiptJobs.save(job);
    }

    /** Classifies only transient upload and processing failures as eligible for retry. */
    private boolean isRetryableError(String errorCode) {
        return ERROR_AWAITING_UPLOAD_TIMEOUT.equals(errorCode)
                || ERROR_QUEUED_TIMEOUT.equals(errorCode)
                || ERROR_OCR_REQUEST_FAILED.equals(errorCode)
                || ERROR_AI_REQUEST_FAILED.equals(errorCode)
                || ERROR_PROCESSING_TIMEOUT.equals(errorCode);
    }
}
