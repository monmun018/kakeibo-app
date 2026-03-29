package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_UNEXPECTED_PROCESSING_FAILURE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_RUNNING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_SUCCEEDED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_AI_DONE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_AI_PARSING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_DRAFT_READY;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_DRAFT_SAVING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_ERROR;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_NORMALIZING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_OCR_DONE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_OCR_RUNNING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_PROCESSING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import com.example.kakeibo.api.error.UnprocessableException;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingException;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser.ParsedReceiptResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.OcrProcessingResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.StoredReceiptFile;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ProcessQueuedJobUseCase {

    private final ReceiptOcrUseCaseSupport support;

    @Transactional(noRollbackFor = UnprocessableException.class)
    public void handle(UUID jobId) {
        ReceiptProcessingJobEntity job = support.receiptProcessingJobRepository().findForUpdate(jobId).orElse(null);
        if (job == null) {
            return;
        }
        if (!JOB_QUEUED.equals(job.getJobStatus()) && !JOB_RUNNING.equals(job.getJobStatus())) {
            return;
        }
        ReceiptSessionEntity session = job.getReceipt();
        if (!STATUS_PROCESSING.equals(session.getReceiptStatus())
                || session.getObjectKey() == null
                || !support.objectStorage().exists(session.getObjectKey())) {
            support.markFailed(session, job, STAGE_ERROR, ERROR_UNEXPECTED_PROCESSING_FAILURE, "Receipt is not ready for processing");
            return;
        }

        Observation observation = support.metrics().startProcessingObservation(session.getId(), job.getId());
        observation.start();
        try {
            try (Observation.Scope ignored = observation.openScope()) {
                List<StoredReceiptFile> files = List.of(
                        new StoredReceiptFile(session.getOriginalFileName(), session.getOriginalContentType(), session.getObjectKey()));
                ReceiptOcrUseCaseSupport.ProcessingAuditSnapshot auditSnapshot = support.captureAuditSnapshot(files);
                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                support.metrics().recordQueueWait(job.getQueuedAt(), now);
                session.setProcessingStartedAt(session.getProcessingStartedAt() == null ? now : session.getProcessingStartedAt());
                support.applyAuditMetadata(session, job, auditSnapshot);
                support.setStage(session, job, JOB_RUNNING, STAGE_NORMALIZING, now);

                support.setStage(session, job, JOB_RUNNING, STAGE_OCR_RUNNING, OffsetDateTime.now(ZoneOffset.UTC));
                Timer.Sample ocrSample = support.metrics().startSample();
                OcrProcessingResult ocrResult = support.ocrProcessor().process(files);
                support.metrics().recordStageDuration("ocr", ocrSample);
                support.setStage(session, job, JOB_RUNNING, STAGE_OCR_DONE, OffsetDateTime.now(ZoneOffset.UTC));

                support.setStage(session, job, JOB_RUNNING, STAGE_AI_PARSING, OffsetDateTime.now(ZoneOffset.UTC));
                Timer.Sample parseSample = support.metrics().startSample();
                ParsedReceiptResult parsedResult = support.receiptTextParser().parse(ocrResult.rawText(), ocrResult.confidenceScore());
                support.metrics().recordStageDuration("ai_parse", parseSample);
                OcrProcessingResult mergedResult = support.mergeResults(ocrResult, parsedResult);
                support.setStage(session, job, JOB_RUNNING, STAGE_AI_DONE, OffsetDateTime.now(ZoneOffset.UTC));

                support.setStage(session, job, JOB_RUNNING, STAGE_DRAFT_SAVING, OffsetDateTime.now(ZoneOffset.UTC));
                Timer.Sample draftSaveSample = support.metrics().startSample();
                ReceiptDraftEntity draft = support.upsertDraft(session, mergedResult, auditSnapshot);
                support.metrics().recordStageDuration("draft_save", draftSaveSample);

                OffsetDateTime completedAt = OffsetDateTime.now(ZoneOffset.UTC);
                session.setReceiptStatus(STATUS_READY_FOR_REVIEW);
                session.setProcessingStage(STAGE_DRAFT_READY);
                session.setMerchantPreview(draft.getMerchantName());
                session.setTotalPreview(draft.getTotal());
                session.setCurrencyPreview(draft.getCurrency());
                session.setRetryable(false);
                session.setErrorCode(null);
                session.setErrorMessage(null);
                session.setCompletedAt(completedAt);
                session.setLastStageUpdatedAt(completedAt);
                session.setUpdatedAt(completedAt);
                support.receiptSessionRepository().save(session);

                job.setJobStatus(JOB_SUCCEEDED);
                job.setStage(STAGE_DRAFT_READY);
                job.setRetryable(false);
                job.setErrorCode(null);
                job.setErrorMessage(null);
                job.setFinishedAt(completedAt);
                job.setLastHeartbeatAt(completedAt);
                job.setUpdatedAt(completedAt);
                support.receiptProcessingJobRepository().save(job);
            }
        } catch (ReceiptProcessingException ex) {
            support.markFailed(session, job, ex.getStage(), ex.getErrorCode(), ex.getMessage());
        } catch (UnprocessableException ex) {
            String stage = job.getStage() == null ? STAGE_ERROR : job.getStage();
            String errorCode = STAGE_AI_PARSING.equals(stage) || STAGE_AI_DONE.equals(stage)
                    ? ERROR_AI_REQUEST_FAILED
                    : ERROR_OCR_REQUEST_FAILED;
            support.markFailed(session, job, STAGE_ERROR, errorCode, ex.getMessage());
        } catch (Exception ex) {
            support.markFailed(session, job, STAGE_ERROR, ERROR_UNEXPECTED_PROCESSING_FAILURE, "Processing failed");
        } finally {
            observation.stop();
        }
    }
}
