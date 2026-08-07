package kakeibo.contexts.receipt.application.workflow;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.DraftSummaryResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ErrorResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.FileInfoResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetReceiptQuery;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.JobInfoResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.PreviewResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptDetailResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.WarningResult;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Assembles the authoritative receipt detail from session, draft and latest processing attempt. */
@Component
@RequiredArgsConstructor
public class GetReceiptUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /** Returns receipt detail only when the receipt belongs to the querying user. */
  @Transactional(readOnly = true)
  public ReceiptDetailResult handle(GetReceiptQuery query) {
    ReceiptSession session =
        support
            .receiptSessions()
            .findOwned(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    ReceiptProcessingJob latestJob = support.latestJob(session.getId());
    ReceiptDraft draft = support.receiptDrafts().findByReceiptId(session.getId()).orElse(null);
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    PreviewResult preview = support.buildPreview(session, now);
    ErrorResult error =
        session.getErrorCode() == null
            ? null
            : new ErrorResult(session.getErrorCode(), session.getErrorMessage());
    DraftSummaryResult draftSummary =
        draft == null
            ? null
            : new DraftSummaryResult(
                draft.getId(),
                draft.getMerchantName(),
                draft.getTotal(),
                draft.getCurrency(),
                draft.getUpdatedAt());
    List<WarningResult> warnings =
        draft == null ? List.of() : support.readWarnings(draft.getWarningsJson());
    return new ReceiptDetailResult(
        session.getId(),
        session.getReceiptStatus(),
        session.getProcessingStage(),
        session.getUploadedAt(),
        new FileInfoResult(
            session.getOriginalFileName(),
            session.getOriginalContentType(),
            session.getOriginalSizeBytes()),
        preview,
        warnings,
        error,
        draftSummary,
        support.toAuditResult(session),
        session.getConfirmedTransactionId(),
        session.isRetryable(),
        latestJob == null
            ? null
            : new JobInfoResult(
                latestJob.getId(),
                latestJob.getJobStatus(),
                latestJob.getStage(),
                latestJob.getAttemptNo(),
                latestJob.getErrorCode(),
                latestJob.getErrorMessage(),
                support.toAuditResult(latestJob),
                latestJob.getStartedAt(),
                latestJob.getFinishedAt()));
  }
}
