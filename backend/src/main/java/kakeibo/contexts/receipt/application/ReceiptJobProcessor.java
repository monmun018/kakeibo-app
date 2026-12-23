package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_ACTIVE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_UNEXPECTED_PROCESSING_FAILURE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_RUNNING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_AI_DONE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_AI_PARSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_DRAFT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_DRAFT_SAVING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_ERROR;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_NORMALIZING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_OCR_DONE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_OCR_RUNNING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.ProcessingSnapshot;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.UnprocessableException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Runs the OCR-to-draft state machine for one durable queued Receipt attempt. */
@Service
@RequiredArgsConstructor
public class ReceiptJobProcessor {

    private static final Logger log = LoggerFactory.getLogger(ReceiptJobProcessor.class);

    private final ReceiptSessionRepository receiptSessions;
    private final ReceiptJobRepository receiptJobs;
    private final ReceiptDraftRepository receiptDrafts;
    private final ReceiptObjectStoragePort objectStorage;
    private final ReceiptOcrPort ocr;
    private final ReceiptTextParserPort parser;
    private final ReceiptMetricsPort metrics;
    private final ReceiptJsonCodec jsonCodec;
    private final ReceiptAuditTrail auditTrail;
    private final ReceiptEventOutboxPort receiptEvents;
    private final UuidGenerator uuidGenerator;

    /**
     * Claims a queued job, ignores terminal duplicate deliveries, and persists each processing stage.
     */
    @Transactional(noRollbackFor = UnprocessableException.class)
    public void process(UUID jobId) {
        ReceiptProcessingJob job = receiptJobs.findForUpdate(jobId).orElse(null);
        if (job == null
                || (!JOB_QUEUED.equals(job.getJobStatus()) && !JOB_RUNNING.equals(job.getJobStatus()))) {
            return;
        }
        ReceiptSession session = job.getReceipt();
        if (!STATUS_PROCESSING.equals(session.getReceiptStatus())
                || session.getObjectKey() == null
                || !objectStorage.exists(session.getObjectKey())) {
            markFailed(
                    session,
                    job,
                    STAGE_ERROR,
                    ERROR_UNEXPECTED_PROCESSING_FAILURE,
                    "Receipt is not ready for processing");
            return;
        }
        ObservationHandle observation = metrics.openProcessingObservation(session.getId(), job.getId());
        observation.start();
        try {
            try (ScopeHandle ignored = observation.openScope()) {
                List<StoredReceiptFile> files =
                        List.of(
                                new StoredReceiptFile(
                                        session.getOriginalFileName(),
                                        session.getOriginalContentType(),
                                        session.getObjectKey()));
                ProcessingSnapshot audit =
                        auditTrail.capture(ocr.auditMetadata(files), parser.auditMetadata());
                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                metrics.recordQueueWait(job.getQueuedAt(), now);
                session.setProcessingStartedAt(
                        session.getProcessingStartedAt() == null ? now : session.getProcessingStartedAt());
                auditTrail.apply(session, job, audit);
                setStage(session, job, JOB_RUNNING, STAGE_NORMALIZING, now);
                setStage(session, job, JOB_RUNNING, STAGE_OCR_RUNNING, utcNow());
                TimerHandle ocrSample = metrics.startTimer();
                OcrProcessingResult ocrResult = ocr.process(files);
                metrics.recordStageDuration("ocr", ocrSample);
                setStage(session, job, JOB_RUNNING, STAGE_OCR_DONE, utcNow());
                boolean isSelfStructured =
                        (ocr != null && ocr.isSelfStructured())
                                || (ocrResult != null && ocrResult.isStructured());
                ParsedReceiptResult parsed = null;
                if (!isSelfStructured && parser != null) {
                    setStage(session, job, JOB_RUNNING, STAGE_AI_PARSING, utcNow());
                    TimerHandle parseSample = metrics.startTimer();
                    parsed = parser.parse(ocrResult.rawText(), ocrResult.confidenceScore());
                    metrics.recordStageDuration("ai_parse", parseSample);
                }
                OcrProcessingResult merged = parsed != null ? mergeResults(ocrResult, parsed) : ocrResult;
                setStage(session, job, JOB_RUNNING, STAGE_AI_DONE, utcNow());
                setStage(session, job, JOB_RUNNING, STAGE_DRAFT_SAVING, utcNow());
                TimerHandle draftSample = metrics.startTimer();
                ReceiptDraft draft = upsertDraft(session, merged, audit);
                metrics.recordStageDuration("draft_save", draftSample);
                complete(session, job, draft, utcNow());
            }
        } catch (ReceiptProcessingException ex) {
            markFailed(session, job, ex.getStage(), ex.getErrorCode(), ex.getMessage());
        } catch (UnprocessableException ex) {
            String stage = job.getStage() == null ? STAGE_ERROR : job.getStage();
            String errorCode =
                    STAGE_AI_PARSING.equals(stage) || STAGE_AI_DONE.equals(stage)
                            ? ERROR_AI_REQUEST_FAILED
                            : ERROR_OCR_REQUEST_FAILED;
            markFailed(session, job, STAGE_ERROR, errorCode, ex.getMessage());
        } catch (Exception ex) {
            markFailed(
                    session, job, STAGE_ERROR, ERROR_UNEXPECTED_PROCESSING_FAILURE, "Processing failed");
        } finally {
            observation.stop();
        }
    }

    /** Applies one consistent terminal failure across Receipt session, job, and metrics state. */
    void markFailed(
            ReceiptSession session,
            ReceiptProcessingJob job,
            String failedStage,
            String errorCode,
            String message) {
        OffsetDateTime now = utcNow();
        log.warn(
                "Receipt OCR failed receiptId={} jobId={} stage={} errorCode={} message={}",
                session.getId(),
                job.getId(),
                failedStage,
                errorCode,
                message);
        metrics.recordFailure(failedStage, errorCode);
        session.setReceiptStatus(STATUS_FAILED);
        session.setProcessingStage(STAGE_ERROR);
        session.setErrorCode(errorCode);
        session.setErrorMessage(trimToNull(message, 500));
        session.setRetryable(isRetryableError(errorCode));
        session.setCompletedAt(now);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
        receiptSessions.save(session);
        job.setJobStatus(JOB_FAILED);
        job.setStage(failedStage == null ? STAGE_ERROR : failedStage);
        job.setErrorCode(errorCode);
        job.setErrorMessage(trimToNull(message, 500));
        job.setRetryable(isRetryableError(errorCode));
        job.setFinishedAt(now);
        job.setLastHeartbeatAt(now);
        job.setUpdatedAt(now);
        receiptJobs.save(job);
    }

    /**
     * Advances the receipt and its active job together so their externally observed processing state
     * cannot diverge.
     */
    private void setStage(
            ReceiptSession session,
            ReceiptProcessingJob job,
            String jobStatus,
            String stage,
            OffsetDateTime now) {
        session.setProcessingStage(stage);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
        job.setJobStatus(jobStatus);
        job.setStage(stage);
        job.setLastHeartbeatAt(now);
        if (job.getStartedAt() == null) {
            job.setStartedAt(now);
        }
        job.setUpdatedAt(now);
        receiptSessions.save(session);
        receiptJobs.save(job);
    }

    /**
     * Creates or replaces the review draft from the latest processing result and stores the raw
     * payload references used for audit.
     */
    private ReceiptDraft upsertDraft(
            ReceiptSession session, OcrProcessingResult result, ProcessingSnapshot audit) {
        ReceiptDraft draft =
                receiptDrafts.findByReceiptId(session.getId()).orElseGet(ReceiptDraft::new);
        OffsetDateTime now = utcNow();
        if (draft.getId() == null) {
            draft.setReceipt(session);
            draft.setDraftStatus(DRAFT_ACTIVE);
            draft.setCreatedAt(now);
            draft.setWarningsJson("[]");
            draft.setItemsJson("[]");
        }
        draft.setMerchantName(trimToNull(result.merchantName(), 160));
        draft.setPurchasedAt(result.purchasedAt());
        draft.setCurrency(
                result.currency() != null ? result.currency().toUpperCase(Locale.ROOT) : "JPY");
        draft.setSubtotal(result.subtotal());
        draft.setTax(result.tax());
        draft.setTotal(result.total());
        draft.setItemsJson(jsonCodec.write(result.items()));
        draft.setWarningsJson(jsonCodec.write(result.warnings()));
        draft.setConfidenceScore(result.confidenceScore());
        auditTrail.apply(draft, audit);
        draft.setRawOcrTextRef(writeRawPayload(session, "ocr.txt", result.rawText()));
        draft.setRawAiOutputRef(writeRawPayload(session, "ai.json", result.rawLlmOutput()));
        draft.setUpdatedAt(now);
        return receiptDrafts.save(draft);
    }

    /**
     * Combines OCR evidence with parser interpretation, retaining both warning sets and averaging
     * confidence when both stages provide it.
     */
    private OcrProcessingResult mergeResults(
            OcrProcessingResult ocrResult, ParsedReceiptResult parsed) {
        List<ReceiptOcrPort.WarningResult> warnings = new ArrayList<>();
        warnings.addAll(ocrResult.warnings());
        warnings.addAll(parsed.warnings());
        BigDecimal confidence = parsed.confidenceScore();
        if (confidence == null) {
            confidence = ocrResult.confidenceScore();
        } else if (ocrResult.confidenceScore() != null) {
            confidence =
                    confidence
                            .add(ocrResult.confidenceScore())
                            .divide(new BigDecimal("2"), 4, RoundingMode.HALF_UP);
        }
        return new OcrProcessingResult(
                ocrResult.rawText(),
                parsed.rawLlmOutput(),
                parsed.parsedJson(),
                parsed.merchantName(),
                parsed.purchasedAt(),
                parsed.currency(),
                parsed.subtotal(),
                parsed.tax(),
                parsed.total(),
                parsed.items(),
                warnings,
                confidence,
                ReceiptFieldMatcher.filterUsableEvidence(ocrResult.evidence()));
    }

    /**
     * Atomically projects a successful draft into the terminal session and job states and emits ready
     * event.
     */
    private void complete(
            ReceiptSession session,
            ReceiptProcessingJob job,
            ReceiptDraft draft,
            OffsetDateTime completedAt) {
        // Step 1: Update and persist terminal session state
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
        receiptSessions.save(session);

        // Step 2: Update and persist terminal job state
        job.setJobStatus(JOB_SUCCEEDED);
        job.setStage(STAGE_DRAFT_READY);
        job.setRetryable(false);
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(completedAt);
        job.setLastHeartbeatAt(completedAt);
        job.setUpdatedAt(completedAt);
        receiptJobs.save(job);

        // Step 3: Append ready-for-review domain fact atomically in the same transaction
        receiptEvents.appendReadyForReview(
                new ReceiptReadyForReviewV1(
                        uuidGenerator.generate(), session.getUserId(), session.getId(), completedAt));
    }

    /** Writes non-empty diagnostic payloads and returns their opaque storage reference. */
    private String writeRawPayload(ReceiptSession session, String fileName, String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String key = objectStorage.buildRawPayloadKey(session.getUserId(), session.getId(), fileName);
        objectStorage.writeString(key, content);
        return key;
    }

    /** Classifies only transient upload and processing failures as eligible for retry. */
    private boolean isRetryableError(String errorCode) {
        return ERROR_AWAITING_UPLOAD_TIMEOUT.equals(errorCode)
                || ERROR_QUEUED_TIMEOUT.equals(errorCode)
                || ERROR_OCR_REQUEST_FAILED.equals(errorCode)
                || ERROR_AI_REQUEST_FAILED.equals(errorCode)
                || ERROR_PROCESSING_TIMEOUT.equals(errorCode);
    }

    private String trimToNull(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    private OffsetDateTime utcNow() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
