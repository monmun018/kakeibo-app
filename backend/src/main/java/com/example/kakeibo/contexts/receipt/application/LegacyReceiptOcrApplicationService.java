package com.example.kakeibo.contexts.receipt.application;

import com.example.kakeibo.contexts.receipt.application.port.ReceiptWorkflowPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class LegacyReceiptOcrApplicationService {

    private final ReceiptWorkflowPort receiptWorkflowPort;

    public LegacyReceiptOcrApplicationService(ReceiptWorkflowPort receiptWorkflowPort) {
        this.receiptWorkflowPort = receiptWorkflowPort;
    }

    public ReceiptCreatedResult createReceipt(CreateReceiptCommand command) {
        return receiptWorkflowPort.createReceipt(command);
    }

    public ReceiptFileUploadResult uploadFile(UploadFileCommand command) {
        return receiptWorkflowPort.uploadFile(command);
    }

    public ReceiptProcessQueuedResult processReceipt(ProcessReceiptCommand command) {
        return receiptWorkflowPort.processReceipt(command);
    }

    public ReceiptStatusResult getReceipt(GetReceiptQuery query) {
        return receiptWorkflowPort.getReceipt(query);
    }

    public ReceiptDraftResult getDraft(GetDraftQuery query) {
        return receiptWorkflowPort.getDraft(query);
    }

    public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
        return receiptWorkflowPort.updateDraft(command);
    }

    public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
        return receiptWorkflowPort.confirmDraft(command);
    }

    public AcceptedResult feedback(FeedbackCommand command) {
        return receiptWorkflowPort.feedback(command);
    }

    public int cleanupRawPayloads(OffsetDateTime cutoff) {
        return receiptWorkflowPort.cleanupRawPayloads(cutoff);
    }

    public int failTimedOutJobs(OffsetDateTime cutoff) {
        return receiptWorkflowPort.failTimedOutJobs(cutoff);
    }

    public record ReceiptFileSpec(String fileName, String contentType, long sizeBytes) {
    }

    public record ReceiptBinaryUpload(String fileName, String contentType, byte[] bytes) {
    }

    public record DraftItemInput(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {
    }

    public record CreateReceiptCommand(UUID userId, List<ReceiptFileSpec> files) {
    }

    public record UploadFileCommand(UUID userId, UUID receiptId, String fileId, ReceiptBinaryUpload file) {
    }

    public record ProcessReceiptCommand(UUID userId, UUID receiptId, Boolean forceReprocess) {
    }

    public record GetReceiptQuery(UUID userId, UUID receiptId) {
    }

    public record GetDraftQuery(UUID userId, UUID receiptId) {
    }

    public record UpdateDraftCommand(
            UUID userId,
            UUID draftId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemInput> items) {
    }

    public record ConfirmDraftCommand(
            UUID userId,
            UUID draftId,
            String idempotencyKey,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            LocalDate txnDateOverride) {
    }

    public record FeedbackCommand(
            UUID userId,
            UUID receiptId,
            String wrongField,
            String correctedValue,
            String note) {
    }

    public record UploadTargetResult(String fileId, String fileName, String objectKey, String uploadUrl) {
    }

    public record ReceiptCreatedResult(UUID receiptId, String status, List<UploadTargetResult> uploads) {
    }

    public record ReceiptFileUploadResult(UUID receiptId, String fileId, String status) {
    }

    public record ReceiptProcessQueuedResult(UUID receiptId, UUID jobId, String status) {
    }

    public record JobSummaryResult(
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
            String errorMessage) {
    }

    public record ReceiptStatusResult(
            UUID receiptId,
            String status,
            String ocrText,
            String ocrEngine,
            String ocrVersion,
            JobSummaryResult latestJob) {
    }

    public record DraftItemResult(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {
    }

    public record DraftWarningResult(String code, String message) {
    }

    public record ReceiptDraftResult(
            UUID draftId,
            UUID receiptId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categorySuggestedId,
            List<DraftItemResult> items,
            List<DraftWarningResult> warnings,
            BigDecimal confidenceScore,
            boolean confirmed) {
    }

    public record ReceiptConfirmResult(UUID draftId, UUID transactionId, String status, OffsetDateTime confirmedAt) {
    }

    public record AcceptedResult(String status) {
    }
}
