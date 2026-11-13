package kakeibo.api.contract.receipt;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ReceiptOcrDtos {

    public record ReceiptCapabilitiesResponse(
            long maxFileBytes,
            int maxPagesPerReceipt,
            int maxReceiptsPerBatch,
            List<String> supportedMimeTypes,
            String processingMode,
            String profile) {
        public ReceiptCapabilitiesResponse(
                long maxFileBytes,
                int maxPagesPerReceipt,
                int maxReceiptsPerBatch,
                List<String> supportedMimeTypes) {
            this(
                    maxFileBytes,
                    maxPagesPerReceipt,
                    maxReceiptsPerBatch,
                    supportedMimeTypes,
                    "legacy",
                    "legacy");
        }
    }

    public record UploadManifestRequest(
            @NotNull @Valid List<AssetDeclarationRequest> assets, Boolean allowDuplicate) {}

    public record AssetDeclarationRequest(
            @NotBlank String fileName,
            @NotBlank String contentType,
            @NotNull @Positive Long sizeBytes,
            String sha256) {}

    public record UploadManifestResponse(
            UUID receiptId, UUID duplicateReceiptId, List<UploadIntentItemResponse> intents) {}

    public record UploadIntentItemResponse(
            UUID intentId,
            int ordinal,
            String url,
            Map<String, String> headers,
            OffsetDateTime expiresAt) {}

    public record CompleteAssetUploadResponse(UUID receiptId, UUID intentId, String status) {}

    public record UploadAssetBinaryResponse(UUID receiptId, UUID intentId, String status) {}

    public record PatchDraftRequest(
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note,
            List<PatchDraftItemRequest> items) {}

    public record PatchDraftItemRequest(
            Integer ordinal,
            String label,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal amount) {}

    public record ConfirmReceiptRequest(
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note,
            List<PatchDraftItemRequest> items) {}

    public record ConfirmReceiptResponse(UUID transactionId) {}

    public record CancelReceiptResponse(UUID receiptId, String status) {}

    public record RegisterUploadRequest(
            @NotBlank @Size(max = 200) String fileName,
            @NotBlank @Size(max = 100) String contentType,
            @NotNull @Positive Long sizeBytes) {}

    public record RegisterUploadResponse(
            UUID receiptId, String receiptStatus, UploadInstruction upload, OffsetDateTime expiresAt) {}

    public record UploadInstruction(String method, String url, String contentType) {}

    public record UploadBinaryResponse(
            UUID receiptId, String receiptStatus, String processingStage, OffsetDateTime uploadedAt) {}

    public record RetryReceiptResponse(
            UUID receiptId, String receiptStatus, String processingStage, UUID jobId, int attemptNo) {}

    public record ReceiptListResponse(
            List<ReceiptListItem> items, String nextCursor, Map<String, Long> statusCounts) {
        public ReceiptListResponse(List<ReceiptListItem> items, String nextCursor) {
            this(items, nextCursor, Map.of());
        }
    }

    public record ReceiptListItem(
            UUID receiptId,
            OffsetDateTime uploadedAt,
            String receiptStatus,
            String merchantPreview,
            BigDecimal totalPreview,
            String currencyPreview,
            String previewUrl,
            OffsetDateTime previewUrlExpiresAt,
            boolean retryable,
            LocalDate transactionDate,
            String fileName,
            UUID confirmedTransactionId) {
        public ReceiptListItem(
                UUID receiptId,
                OffsetDateTime uploadedAt,
                String receiptStatus,
                String merchantPreview,
                BigDecimal totalPreview,
                String currencyPreview,
                String previewUrl,
                OffsetDateTime previewUrlExpiresAt,
                boolean retryable) {
            this(
                    receiptId,
                    uploadedAt,
                    receiptStatus,
                    merchantPreview,
                    totalPreview,
                    currencyPreview,
                    previewUrl,
                    previewUrlExpiresAt,
                    retryable,
                    null,
                    null,
                    null);
        }
    }

    public record ReceiptDetailResponse(
            UUID receiptId,
            String receiptStatus,
            String processingStage,
            OffsetDateTime uploadedAt,
            FileInfo file,
            PreviewInfo preview,
            List<DraftWarning> warnings,
            ErrorInfo error,
            DraftSummary draftSummary,
            ProcessingAuditInfo audit,
            UUID confirmedTransactionId,
            boolean retryable,
            JobInfo latestJob) {}

    public record FileInfo(String fileName, String contentType, long sizeBytes) {}

    public record PreviewInfo(String url, OffsetDateTime expiresAt, String contentType) {}

    public record ErrorInfo(String code, String message) {}

    public record DraftSummary(
            UUID draftId,
            String merchantName,
            BigDecimal total,
            String currency,
            OffsetDateTime updatedAt) {}

    public record JobInfo(
            UUID jobId,
            String jobStatus,
            String stage,
            int attemptNo,
            String errorCode,
            String errorMessage,
            ProcessingAuditInfo audit,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt) {}

    public record ProcessingAuditInfo(
            String ocrProvider,
            String ocrEngine,
            String parserProvider,
            String parserModel,
            String parserPromptVersion) {}

    /** Grounded bounding box coordinate evidence linking an extracted field to source page. */
    public record ReceiptEvidenceDto(
            UUID id,
            String fieldPath,
            UUID pageId,
            UUID assetId,
            Integer pageNumber,
            Integer receiptPageOrdinal,
            BoundingBoxDto boundingBox,
            String extractedText,
            BigDecimal confidenceScore) {
        /** Keeps source compatibility for clients constructing the original evidence envelope. */
        public ReceiptEvidenceDto(
                UUID id,
                String fieldPath,
                UUID pageId,
                BoundingBoxDto boundingBox,
                String extractedText,
                BigDecimal confidenceScore) {
            this(id, fieldPath, pageId, null, null, null, boundingBox, extractedText, confidenceScore);
        }
    }

    /** Bounding box coordinates normalized across 0-1000 coordinate space. */
    public record BoundingBoxDto(Integer ymin, Integer xmin, Integer ymax, Integer xmax) {}

    public record ReceiptDraftResponse(
            UUID draftId,
            UUID receiptId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note,
            List<DraftItem> items,
            List<ReceiptEvidenceDto> evidence,
            List<DraftWarning> warnings,
            BigDecimal confidenceScore,
            ProcessingAuditInfo audit,
            long version,
            OffsetDateTime updatedAt,
            boolean editable) {}

    public record DraftItem(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    public record DraftWarning(String code, String message) {}

    public record UpdateDraftRequest(
            @NotNull Long expectedVersion,
            @Size(max = 160) String merchantName,
            LocalDate purchasedAt,
            @Size(max = 10) String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<@Valid DraftItemRequest> items) {}

    public record DraftItemRequest(
            @NotBlank @Size(max = 200) String name,
            BigDecimal qty,
            BigDecimal unitPrice,
            @NotNull BigDecimal amount) {}

    public record ConfirmDraftRequest(
            @NotNull Long expectedDraftVersion,
            @NotNull UUID accountId,
            UUID categoryId,
            @Size(max = 300) String noteTemplate,
            LocalDate txnDateOverride) {}

    public record ConfirmDraftResponse(
            UUID transactionId, UUID draftId, UUID receiptId, String receiptStatus) {}
}
