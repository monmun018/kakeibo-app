package com.example.kakeibo.contexts.receipt.infrastructure.external;

import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.CleanupRawPayloadsUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.ConfirmDraftUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.FailTimedOutJobsUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.GetDraftUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.GetPreviewUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.GetReceiptUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.ListReceiptsUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.ProcessQueuedJobUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.RegisterUploadUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.RetryReceiptUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.UpdateDraftUseCase;
import com.example.kakeibo.contexts.receipt.infrastructure.external.usecase.UploadBinaryUseCase;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReceiptOcrApplicationService {

    private final RegisterUploadUseCase registerUploadUseCase;
    private final UploadBinaryUseCase uploadBinaryUseCase;
    private final RetryReceiptUseCase retryReceiptUseCase;
    private final ListReceiptsUseCase listReceiptsUseCase;
    private final GetReceiptUseCase getReceiptUseCase;
    private final GetDraftUseCase getDraftUseCase;
    private final GetPreviewUseCase getPreviewUseCase;
    private final UpdateDraftUseCase updateDraftUseCase;
    private final ConfirmDraftUseCase confirmDraftUseCase;
    private final ProcessQueuedJobUseCase processQueuedJobUseCase;
    private final CleanupRawPayloadsUseCase cleanupRawPayloadsUseCase;
    private final FailTimedOutJobsUseCase failTimedOutJobsUseCase;

    public RegisterUploadResult registerUpload(RegisterUploadCommand command) {
        return registerUploadUseCase.handle(command);
    }

    public UploadBinaryResult uploadBinary(UploadBinaryCommand command) {
        return uploadBinaryUseCase.handle(command);
    }

    public RetryReceiptResult retryReceipt(RetryReceiptCommand command) {
        return retryReceiptUseCase.handle(command);
    }

    public ListReceiptsResult listReceipts(ListReceiptsQuery query) {
        return listReceiptsUseCase.handle(query);
    }

    public ReceiptDetailResult getReceipt(GetReceiptQuery query) {
        return getReceiptUseCase.handle(query);
    }

    public ReceiptDraftResult getDraft(GetDraftQuery query) {
        return getDraftUseCase.handle(query);
    }

    public PreviewResult getPreview(GetPreviewQuery query) {
        return getPreviewUseCase.handle(query);
    }

    public PreviewContentResult loadPreviewContent(UUID receiptId, String previewToken) {
        return getPreviewUseCase.loadContent(receiptId, previewToken);
    }

    public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
        return updateDraftUseCase.handle(command);
    }

    public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
        return confirmDraftUseCase.handle(command);
    }

    public void processQueuedJob(UUID jobId) {
        processQueuedJobUseCase.handle(jobId);
    }

    public int cleanupRawPayloads(OffsetDateTime cutoff) {
        return cleanupRawPayloadsUseCase.handle(cutoff);
    }

    public int failTimedOutJobs() {
        return failTimedOutJobsUseCase.handle();
    }

    public record RegisterUploadCommand(UUID userId, String fileName, String contentType, long sizeBytes) {}
    public record RegisterUploadResult(UUID receiptId, String receiptStatus, UploadInstructionResult upload, OffsetDateTime expiresAt) {}
    public record UploadInstructionResult(String method, String url, String contentType) {}
    public record UploadBinaryCommand(UUID userId, UUID receiptId, String fileName, String contentType, byte[] bytes) {}
    public record UploadBinaryResult(UUID receiptId, String receiptStatus, String processingStage, OffsetDateTime uploadedAt) {}
    public record RetryReceiptCommand(UUID userId, UUID receiptId) {}
    public record RetryReceiptResult(UUID receiptId, String receiptStatus, String processingStage, UUID jobId, int attemptNo) {}
    public record ListReceiptsQuery(UUID userId, String status, String cursor, Integer limit) {}
    public record ListReceiptsResult(List<ReceiptListItemResult> items, String nextCursor) {}
    public record ReceiptListItemResult(
            UUID receiptId,
            OffsetDateTime uploadedAt,
            String receiptStatus,
            String merchantPreview,
            BigDecimal totalPreview,
            String currencyPreview,
            String previewUrl,
            OffsetDateTime previewUrlExpiresAt,
            boolean retryable) {}
    public record GetReceiptQuery(UUID userId, UUID receiptId) {}
    public record ReceiptDetailResult(
            UUID receiptId,
            String receiptStatus,
            String processingStage,
            OffsetDateTime uploadedAt,
            FileInfoResult file,
            PreviewResult preview,
            List<WarningResult> warnings,
            ErrorResult error,
            DraftSummaryResult draftSummary,
            ProcessingAuditResult audit,
            UUID confirmedTransactionId,
            boolean retryable,
            JobInfoResult latestJob) {}
    public record FileInfoResult(String fileName, String contentType, long sizeBytes) {}
    public record PreviewResult(String url, OffsetDateTime expiresAt, String contentType) {}
    public record WarningResult(String code, String message) {}
    public record ErrorResult(String code, String message) {}
    public record DraftSummaryResult(UUID draftId, String merchantName, BigDecimal total, String currency, OffsetDateTime updatedAt) {}
    public record JobInfoResult(
            UUID jobId,
            String jobStatus,
            String stage,
            int attemptNo,
            String errorCode,
            String errorMessage,
            ProcessingAuditResult audit,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt) {}
    public record ProcessingAuditResult(
            String ocrProvider,
            String ocrEngine,
            String parserProvider,
            String parserModel,
            String parserPromptVersion) {}
    public record GetDraftQuery(UUID userId, UUID receiptId) {}
    public record ReceiptDraftResult(
            UUID draftId,
            UUID receiptId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemResult> items,
            List<WarningResult> warnings,
            BigDecimal confidenceScore,
            ProcessingAuditResult audit,
            long version,
            OffsetDateTime updatedAt,
            boolean editable) {}
    public record DraftItemResult(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}
    public record UpdateDraftCommand(
            UUID userId,
            UUID draftId,
            Long expectedVersion,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemResult> items) {}
    public record ConfirmDraftCommand(
            UUID userId,
            UUID draftId,
            String idempotencyKey,
            Long expectedDraftVersion,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            LocalDate txnDateOverride) {}
    public record ReceiptConfirmResult(UUID draftId, UUID transactionId, UUID receiptId, String receiptStatus) {}
    public record GetPreviewQuery(UUID userId, UUID receiptId) {}
    public record PreviewContentResult(byte[] bytes, String contentType, String fileName) {}
}
