package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.util.List;
import kakeibo.contexts.receipt.application.ReceiptQueryService.DraftItemResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.DraftSummaryResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ErrorResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.FileInfoResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.JobInfoResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.PreviewResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ProcessingAuditResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDetailResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptListItemResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.WarningResult;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

/** Maps Receipt domain state to stable application query results. */
@Component
public final class ReceiptResultMapper {

  private final ReceiptJsonCodec jsonCodec;

  /** Creates the mapper with defensive JSON decoding for persisted draft projections. */
  public ReceiptResultMapper(ReceiptJsonCodec jsonCodec) {
    this.jsonCodec = jsonCodec;
  }

  /** Maps one session to its compact history projection. */
  public ReceiptListItemResult toListItem(ReceiptSession session, PreviewResult preview) {
    return new ReceiptListItemResult(
        session.getId(),
        session.getUploadedAt(),
        session.getReceiptStatus(),
        session.getMerchantPreview(),
        session.getTotalPreview(),
        session.getCurrencyPreview(),
        preview != null ? preview.url() : null,
        preview != null ? preview.expiresAt() : null,
        session.isRetryable());
  }

  /** Maps aggregate state to the authoritative receipt detail result. */
  public ReceiptDetailResult toReceiptDetail(
      ReceiptSession session,
      ReceiptDraft draft,
      ReceiptProcessingJob latestJob,
      PreviewResult preview) {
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
        draft == null ? List.of() : readWarnings(draft.getWarningsJson());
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
        toAuditResult(session),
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
                toAuditResult(latestJob),
                latestJob.getStartedAt(),
                latestJob.getFinishedAt()));
  }

  /** Maps an editable draft with its optimistic version and audit attribution. */
  public ReceiptDraftResult toDraftResult(ReceiptDraft draft) {
    List<DraftItemResult> items =
        jsonCodec.read(
            draft.getItemsJson(), new TypeReference<List<DraftItemResult>>() {}, List.of());
    return new ReceiptDraftResult(
        draft.getId(),
        draft.getReceipt().getId(),
        draft.getMerchantName(),
        draft.getPurchasedAt(),
        draft.getCurrency(),
        draft.getSubtotal(),
        draft.getTax(),
        draft.getTotal(),
        draft.getCategoryId(),
        items,
        readWarnings(draft.getWarningsJson()),
        draft.getConfidenceScore(),
        toAuditResult(draft),
        draft.getVersion() == null ? 0L : draft.getVersion(),
        draft.getUpdatedAt(),
        STATUS_READY_FOR_REVIEW.equals(draft.getReceipt().getReceiptStatus()));
  }

  /** Reads persisted warning JSON defensively for client projections. */
  public List<WarningResult> readWarnings(String warningsJson) {
    return jsonCodec.read(warningsJson, new TypeReference<List<WarningResult>>() {}, List.of());
  }

  /** Maps session processing attribution, omitting an entirely empty attribution set. */
  public ProcessingAuditResult toAuditResult(ReceiptSession session) {
    return toAuditResult(
        session.getOcrProvider(),
        session.getOcrEngine(),
        session.getParserProvider(),
        session.getParserModel(),
        session.getParserPromptVersion());
  }

  /** Maps job processing attribution, omitting an entirely empty attribution set. */
  public ProcessingAuditResult toAuditResult(ReceiptProcessingJob job) {
    return toAuditResult(
        job.getOcrProvider(),
        job.getOcrEngine(),
        job.getParserProvider(),
        job.getParserModel(),
        job.getParserPromptVersion());
  }

  /** Maps draft processing attribution, omitting an entirely empty attribution set. */
  public ProcessingAuditResult toAuditResult(ReceiptDraft draft) {
    return toAuditResult(
        draft.getOcrProvider(),
        draft.getOcrEngine(),
        draft.getParserProvider(),
        draft.getParserModel(),
        draft.getParserPromptVersion());
  }

  private ProcessingAuditResult toAuditResult(
      String ocrProvider,
      String ocrEngine,
      String parserProvider,
      String parserModel,
      String parserPromptVersion) {
    if (blank(ocrProvider)
        && blank(ocrEngine)
        && blank(parserProvider)
        && blank(parserModel)
        && blank(parserPromptVersion)) {
      return null;
    }
    return new ProcessingAuditResult(
        ocrProvider, ocrEngine, parserProvider, parserModel, parserPromptVersion);
  }

  private boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
