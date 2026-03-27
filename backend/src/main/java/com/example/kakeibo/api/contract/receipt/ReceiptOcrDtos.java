package com.example.kakeibo.api.contract.receipt;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class ReceiptOcrDtos {

    public record CreateReceiptRequest(@NotEmpty List<@Valid ReceiptFileRequest> files) {}

    public record ReceiptFileRequest(
            @NotBlank @Size(max = 200) String fileName,
            @NotBlank @Size(max = 100) String contentType,
            @NotNull @Positive Long sizeBytes) {}

    public record CreateReceiptResponse(UUID receiptId, String status, List<UploadTarget> uploads) {}

    public record UploadTarget(String fileId, String fileName, String objectKey, String uploadUrl) {}

    public record UploadFileResponse(UUID receiptId, String fileId, String status) {}

    public record ProcessReceiptRequest(Boolean forceReprocess) {}

    public record ProcessReceiptResponse(UUID receiptId, UUID jobId, String status) {}

    public record ReceiptStatusResponse(
            UUID receiptId,
            String status,
            String ocrText,
            String ocrEngine,
            String ocrVersion,
            JobSummary latestJob) {}

    public record JobSummary(
            UUID jobId,
            String status,
            String stage,
            String stageLabel,
            BigDecimal confidenceScore,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt,
            String parsedJson,
            String rawLlmOutput,
            String errorCode,
            String errorMessage) {}

    public record ReceiptDraftResponse(
            UUID draftId,
            UUID receiptId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categorySuggestedId,
            List<DraftItem> items,
            List<DraftWarning> warnings,
            BigDecimal confidenceScore,
            boolean isConfirmed) {}

    public record DraftItem(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    public record DraftWarning(String code, String message) {}

    public record UpdateDraftRequest(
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
            @NotNull UUID accountId,
            UUID categoryId,
            @Size(max = 300) String noteTemplate,
            LocalDate txnDateOverride) {}

    public record ConfirmDraftResponse(UUID draftId, UUID transactionId, String status, OffsetDateTime confirmedAt) {}

    public record ReceiptFeedbackRequest(
            @NotBlank @Size(max = 80) String wrongField,
            @Size(max = 500) String correctedValue,
            @Size(max = 1000) String note) {}

    public record AcceptedResponse(String status) {}
}
