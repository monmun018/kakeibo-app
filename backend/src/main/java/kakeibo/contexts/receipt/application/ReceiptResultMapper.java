package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptQueryService.BoundingBoxResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.DraftItemResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.DraftSummaryResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ErrorResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.FileInfoResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.JobInfoResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.PreviewResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ProcessingAuditResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDetailResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptEvidenceResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptListItemResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.WarningResult;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftItem;
import kakeibo.contexts.receipt.domain.model.ReceiptEvidence;
import kakeibo.contexts.receipt.domain.model.ReceiptPage;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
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

    /** Maps one domain receipt aggregate to its compact history projection. */
    public ReceiptListItemResult toListItem(Receipt receipt, PreviewResult preview) {
        return toListItem(receipt, preview, null, null);
    }

    /**
     * Maps one domain receipt aggregate and associated asset/posting metadata to history projection.
     */
    public ReceiptListItemResult toListItem(
            Receipt receipt, PreviewResult preview, String fileName, UUID confirmedTransactionId) {
        return new ReceiptListItemResult(
                receipt.getId(),
                receipt.getCreatedAt(),
                receipt.getState().name(),
                receipt.getMerchantSummary(),
                receipt.getTotalSummary(),
                receipt.getCurrencySummary(),
                preview != null ? preview.url() : null,
                preview != null ? preview.expiresAt() : null,
                receipt.getState() == ReceiptState.FAILED,
                receipt.getTransactionDateSummary(),
                fileName,
                confirmedTransactionId);
    }

    /** Maps domain receipt, asset, draft, and run state to authoritative receipt detail result. */
    public ReceiptDetailResult toReceiptDetail(
            Receipt receipt,
            ReceiptAsset asset,
            ReceiptDraft draft,
            ReceiptRun latestRun,
            UUID confirmedTransactionId,
            PreviewResult preview) {
        ErrorResult error =
                (receipt.getState() == ReceiptState.FAILED
                                && latestRun != null
                                && latestRun.getErrorCode() != null)
                        ? new ErrorResult(latestRun.getErrorCode(), latestRun.getErrorMessage())
                        : null;
        DraftSummaryResult draftSummary =
                draft == null
                        ? null
                        : new DraftSummaryResult(
                                draft.getId(),
                                draft.getMerchantName(),
                                draft.getTotalAmount(),
                                draft.getCurrency(),
                                draft.getUpdatedAt());
        List<WarningResult> warnings =
                draft == null ? List.of() : readWarnings(draft.getValidationWarnings());
        String stage =
                latestRun != null && latestRun.getStage() != null
                        ? latestRun.getStage().name()
                        : receipt.getState().name();
        FileInfoResult fileInfo =
                asset != null
                        ? new FileInfoResult(
                                asset.getFileName(),
                                asset.getMimeType(),
                                asset.getSizeBytes() != null ? asset.getSizeBytes() : 0L)
                        : new FileInfoResult("receipt", "application/octet-stream", 0L);
        JobInfoResult jobInfo =
                latestRun == null
                        ? null
                        : new JobInfoResult(
                                latestRun.getId(),
                                latestRun.getState() != null ? latestRun.getState().name() : null,
                                latestRun.getStage() != null ? latestRun.getStage().name() : null,
                                latestRun.getAttempt() != null ? latestRun.getAttempt() : 1,
                                latestRun.getErrorCode(),
                                latestRun.getErrorMessage(),
                                null,
                                latestRun.getStartedAt(),
                                latestRun.getFinishedAt());
        return new ReceiptDetailResult(
                receipt.getId(),
                receipt.getState().name(),
                stage,
                receipt.getCreatedAt(),
                fileInfo,
                preview,
                warnings,
                error,
                draftSummary,
                null,
                confirmedTransactionId,
                receipt.getState() == ReceiptState.FAILED,
                jobInfo);
    }

    /** Maps domain receipt, draft, line items, and evidence to the editable draft query result. */
    public ReceiptDraftResult toDraftResult(
            Receipt receipt,
            ReceiptDraft draft,
            List<ReceiptDraftItem> draftItems,
            List<ReceiptEvidence> evidenceList) {
        return toDraftResult(receipt, draft, draftItems, evidenceList, List.of());
    }

    /** Maps draft evidence and joins each box to its persisted page and asset metadata. */
    public ReceiptDraftResult toDraftResult(
            Receipt receipt,
            ReceiptDraft draft,
            List<ReceiptDraftItem> draftItems,
            List<ReceiptEvidence> evidenceList,
            List<ReceiptPage> pages) {
        Map<UUID, ReceiptPage> pagesById =
                pages == null
                        ? Map.of()
                        : pages.stream()
                                .filter(page -> page != null && page.getId() != null)
                                .collect(java.util.stream.Collectors.toMap(ReceiptPage::getId, page -> page));
        List<DraftItemResult> items =
                draftItems != null
                        ? draftItems.stream()
                                .map(
                                        i ->
                                                new DraftItemResult(
                                                        i.getLabel(), i.getQuantity(), i.getUnitPrice(), i.getAmount()))
                                .toList()
                        : List.of();
        List<ReceiptEvidenceResult> evidence =
                evidenceList != null
                        ? evidenceList.stream().map(e -> evidenceResult(e, pagesById)).toList()
                        : List.of();
        return new ReceiptDraftResult(
                draft.getId(),
                receipt.getId(),
                draft.getMerchantName(),
                draft.getTransactionDate(),
                draft.getCurrency(),
                draft.getSubtotal(),
                draft.getTax(),
                draft.getTotalAmount(),
                draft.getTotalAmount(),
                draft.getAccountId(),
                draft.getCategoryId(),
                draft.getNote(),
                items,
                evidence,
                readWarnings(draft.getValidationWarnings()),
                draft.getConfidenceScore(),
                null,
                draft.getVersion() == null ? 1L : draft.getVersion(),
                draft.getUpdatedAt(),
                receipt.getState() == ReceiptState.REVIEW_READY);
    }

    /** Joins a persisted box to page metadata while preserving nulls for missing page joins. */
    private ReceiptEvidenceResult evidenceResult(
            ReceiptEvidence evidence, Map<UUID, ReceiptPage> pagesById) {
        ReceiptPage page = pagesById.get(evidence.getPageId());
        return new ReceiptEvidenceResult(
                evidence.getId(),
                evidence.getFieldPath(),
                evidence.getPageId(),
                page != null ? page.getAssetId() : null,
                page != null ? page.getPageNumber() : null,
                page != null ? page.getReceiptPageOrdinal() : null,
                evidence.getBoxYmin() != null
                        ? new BoundingBoxResult(
                                evidence.getBoxYmin(),
                                evidence.getBoxXmin(),
                                evidence.getBoxYmax(),
                                evidence.getBoxXmax())
                        : null,
                evidence.getExtractedText(),
                evidence.getConfidenceScore());
    }

    /** Maps domain receipt and draft state to the editable draft query result without evidence. */
    public ReceiptDraftResult toDraftResult(
            Receipt receipt, ReceiptDraft draft, List<ReceiptDraftItem> draftItems) {
        return toDraftResult(receipt, draft, draftItems, List.of());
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
                draft.getTotal(),
                draft.getAccountId(),
                draft.getCategoryId(),
                draft.getNote(),
                items,
                List.of(),
                readWarnings(draft.getWarningsJson()),
                draft.getConfidenceScore(),
                toAuditResult(draft),
                draft.getVersion() == null ? 0L : draft.getVersion(),
                draft.getUpdatedAt(),
                STATUS_READY_FOR_REVIEW.equals(draft.getReceipt().getReceiptStatus()));
    }

    /** Reads structured warnings, accepting legacy string arrays without losing warning codes. */
    public List<WarningResult> readWarnings(String warningsJson) {
        // Step 1: Preserve the structured contract used by current drafts.
        List<WarningResult> warnings =
                jsonCodec.read(warningsJson, new TypeReference<List<WarningResult>>() {}, null);
        if (warnings != null) {
            return warnings;
        }

        // Step 2: Recover strings written by older orchestration workers.
        List<String> legacyWarnings =
                jsonCodec.read(warningsJson, new TypeReference<List<String>>() {}, List.of());
        return legacyWarnings == null
                ? List.of()
                : legacyWarnings.stream()
                        .filter(java.util.Objects::nonNull)
                        .map(ReceiptResultMapper::warningFromText)
                        .toList();
    }

    /**
     * Reverses execution's {@code CODE: message} format at the first separator. Only an uppercase
     * machine-code prefix is split; uncoded prose retains its full message and a null code.
     */
    static WarningResult warningFromText(String warning) {
        String separator = ": ";
        int codeEnd = warning.indexOf(separator);
        if (codeEnd > 0 && warning.substring(0, codeEnd).matches("[A-Z][A-Z0-9_]*")) {
            return new WarningResult(
                    warning.substring(0, codeEnd), warning.substring(codeEnd + separator.length()));
        }
        return new WarningResult(null, warning);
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
