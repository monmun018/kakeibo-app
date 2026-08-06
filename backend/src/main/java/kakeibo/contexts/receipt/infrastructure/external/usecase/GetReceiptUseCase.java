package kakeibo.contexts.receipt.infrastructure.external.usecase;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import kakeibo.api.error.NotFoundException;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.DraftSummaryResult;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ErrorResult;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.FileInfoResult;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.GetReceiptQuery;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.JobInfoResult;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.PreviewResult;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptDetailResult;
import kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.WarningResult;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class GetReceiptUseCase {

  private final ReceiptOcrUseCaseSupport support;

  @Transactional(readOnly = true)
  public ReceiptDetailResult handle(GetReceiptQuery query) {
    ReceiptSessionEntity session =
        support
            .receiptSessionRepository()
            .findByIdAndUser_Id(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    ReceiptProcessingJobEntity latestJob = support.latestJob(session.getId());
    ReceiptDraftEntity draft =
        support.receiptDraftRepository().findByReceiptIdWithReceipt(session.getId()).orElse(null);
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
