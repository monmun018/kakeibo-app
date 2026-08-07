package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_UNEXPECTED_PROCESSING_FAILURE;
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
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.UnprocessableException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Runs the OCR-to-draft state machine for one durable queued processing attempt. */
@Component
@RequiredArgsConstructor
public class ProcessQueuedJobUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Claims the job under a lock, ignores duplicate terminal deliveries, and persists every stage
   * transition. Expected processing failures are committed as retryable/non-retryable state rather
   * than rolling back the audit trail.
   */
  @Transactional(noRollbackFor = UnprocessableException.class)
  public void handle(UUID jobId) {
    ReceiptProcessingJob job = support.receiptJobs().findForUpdate(jobId).orElse(null);
    if (job == null) {
      return;
    }
    if (!JOB_QUEUED.equals(job.getJobStatus()) && !JOB_RUNNING.equals(job.getJobStatus())) {
      return;
    }
    ReceiptSession session = job.getReceipt();
    if (!STATUS_PROCESSING.equals(session.getReceiptStatus())
        || session.getObjectKey() == null
        || !support.objectStorage().exists(session.getObjectKey())) {
      support.markFailed(
          session,
          job,
          STAGE_ERROR,
          ERROR_UNEXPECTED_PROCESSING_FAILURE,
          "Receipt is not ready for processing");
      return;
    }

    ObservationHandle observation =
        support.metrics().openProcessingObservation(session.getId(), job.getId());
    observation.start();
    try {
      try (ScopeHandle ignored = observation.openScope()) {
        List<StoredReceiptFile> files =
            List.of(
                new StoredReceiptFile(
                    session.getOriginalFileName(),
                    session.getOriginalContentType(),
                    session.getObjectKey()));
        ReceiptOcrUseCaseSupport.ProcessingAuditSnapshot auditSnapshot =
            support.captureAuditSnapshot(files);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        support.metrics().recordQueueWait(job.getQueuedAt(), now);
        session.setProcessingStartedAt(
            session.getProcessingStartedAt() == null ? now : session.getProcessingStartedAt());
        support.applyAuditMetadata(session, job, auditSnapshot);
        support.setStage(session, job, JOB_RUNNING, STAGE_NORMALIZING, now);

        support.setStage(
            session, job, JOB_RUNNING, STAGE_OCR_RUNNING, OffsetDateTime.now(ZoneOffset.UTC));
        TimerHandle ocrSample = support.metrics().startTimer();
        OcrProcessingResult ocrResult = support.ocrProcessor().process(files);
        support.metrics().recordStageDuration("ocr", ocrSample);
        support.setStage(
            session, job, JOB_RUNNING, STAGE_OCR_DONE, OffsetDateTime.now(ZoneOffset.UTC));

        support.setStage(
            session, job, JOB_RUNNING, STAGE_AI_PARSING, OffsetDateTime.now(ZoneOffset.UTC));
        TimerHandle parseSample = support.metrics().startTimer();
        ParsedReceiptResult parsedResult =
            support.receiptTextParser().parse(ocrResult.rawText(), ocrResult.confidenceScore());
        support.metrics().recordStageDuration("ai_parse", parseSample);
        OcrProcessingResult mergedResult = support.mergeResults(ocrResult, parsedResult);
        support.setStage(
            session, job, JOB_RUNNING, STAGE_AI_DONE, OffsetDateTime.now(ZoneOffset.UTC));

        support.setStage(
            session, job, JOB_RUNNING, STAGE_DRAFT_SAVING, OffsetDateTime.now(ZoneOffset.UTC));
        TimerHandle draftSaveSample = support.metrics().startTimer();
        ReceiptDraft draft = support.upsertDraft(session, mergedResult, auditSnapshot);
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
        support.receiptSessions().save(session);

        job.setJobStatus(JOB_SUCCEEDED);
        job.setStage(STAGE_DRAFT_READY);
        job.setRetryable(false);
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(completedAt);
        job.setLastHeartbeatAt(completedAt);
        job.setUpdatedAt(completedAt);
        support.receiptJobs().save(job);
      }
    } catch (ReceiptProcessingException ex) {
      support.markFailed(session, job, ex.getStage(), ex.getErrorCode(), ex.getMessage());
    } catch (UnprocessableException ex) {
      String stage = job.getStage() == null ? STAGE_ERROR : job.getStage();
      String errorCode =
          STAGE_AI_PARSING.equals(stage) || STAGE_AI_DONE.equals(stage)
              ? ERROR_AI_REQUEST_FAILED
              : ERROR_OCR_REQUEST_FAILED;
      support.markFailed(session, job, STAGE_ERROR, errorCode, ex.getMessage());
    } catch (Exception ex) {
      support.markFailed(
          session, job, STAGE_ERROR, ERROR_UNEXPECTED_PROCESSING_FAILURE, "Processing failed");
    } finally {
      observation.stop();
    }
  }
}
