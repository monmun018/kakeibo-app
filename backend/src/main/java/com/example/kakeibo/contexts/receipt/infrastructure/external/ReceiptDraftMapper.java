package com.example.kakeibo.contexts.receipt.infrastructure.external;

import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.DraftItemResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.DraftWarningResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.JobSummaryResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptStatusResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.OcrProcessingResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptParseJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.TransactionDraftEntity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ReceiptDraftMapper {

    private final ObjectMapper objectMapper;

    ReceiptDraftMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    ReceiptStatusResult toReceiptStatus(ReceiptEntity receipt, Optional<ReceiptParseJobEntity> latestJob) {
        JobSummaryResult summary = latestJob
                .map(job -> new JobSummaryResult(
                        job.getId(),
                        job.getStatus(),
                        job.getStage(),
                        ReceiptProcessingProgress.stageLabel(job.getStage()),
                        job.getConfidenceScore(),
                        job.getStartedAt(),
                        job.getFinishedAt(),
                        job.getParsedJson(),
                        job.getRawLlmOutput(),
                        job.getErrorCode(),
                        job.getErrorMessage()))
                .orElse(null);
        return new ReceiptStatusResult(
                receipt.getId(),
                receipt.getStatus(),
                receipt.getOcrText(),
                receipt.getOcrEngine(),
                receipt.getOcrVersion(),
                summary);
    }

    ReceiptDraftResult toDraftResponse(ReceiptEntity receipt, TransactionDraftEntity draft) {
        List<DraftItemResult> items = readJson(draft.getItemsJson(), new TypeReference<List<DraftItemResult>>() {}, List.of());
        List<DraftWarningResult> warnings = readJson(
                draft.getParseWarningsJson(), new TypeReference<List<DraftWarningResult>>() {}, List.of());
        UUID categorySuggestedId = draft.getCategorySuggested() != null ? draft.getCategorySuggested().getId() : null;
        return new ReceiptDraftResult(
                draft.getId(),
                receipt != null ? receipt.getId() : null,
                draft.getMerchantName(),
                draft.getPurchasedAt(),
                draft.getCurrency(),
                draft.getSubtotal(),
                draft.getTax(),
                draft.getTotal(),
                categorySuggestedId,
                items,
                warnings,
                draft.getConfidenceScore(),
                draft.isConfirmed());
    }

    void applyProcessingResult(TransactionDraftEntity draft, ReceiptEntity receipt, OcrProcessingResult result) {
        if (draft.getId() == null) {
            draft.setUser(receipt.getUser());
            draft.setReceipt(receipt);
        }
        draft.setMerchantName(trimToNull(result.merchantName(), 160));
        draft.setPurchasedAt(result.purchasedAt());
        draft.setCurrency(result.currency() != null ? result.currency().toUpperCase(java.util.Locale.ROOT) : "JPY");
        draft.setSubtotal(result.subtotal());
        draft.setTax(result.tax());
        draft.setTotal(result.total());
        draft.setItemsJson(writeJson(result.items().stream()
                .map(i -> new DraftItemResult(i.name(), i.qty(), i.unitPrice(), i.amount()))
                .toList()));
        draft.setParseWarningsJson(writeJson(result.warnings().stream()
                .map(w -> new DraftWarningResult(w.code(), w.message()))
                .toList()));
        draft.setConfidenceScore(result.confidenceScore());
    }

    ReceiptConfirmResultPayload readConfirmResponse(String payload) {
        try {
            return objectMapper.readValue(payload, ReceiptConfirmResultPayload.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to read confirm response payload");
        }
    }

    String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize JSON payload");
        }
    }

    List<StoredFileMeta> readFileMeta(String json) {
        List<StoredFileMeta> files = readJson(json, new TypeReference<List<StoredFileMeta>>() {}, List.of());
        return files.stream().sorted(Comparator.comparing(StoredFileMeta::fileId)).toList();
    }

    private <T> T readJson(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private String trimToNull(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    record StoredFileMeta(
            String fileId,
            String fileName,
            String contentType,
            long sizeBytes,
            String objectKey,
            String status,
            java.time.OffsetDateTime uploadedAt) {}

    record ReceiptConfirmResultPayload(
            java.util.UUID draftId,
            java.util.UUID transactionId,
            String status,
            java.time.OffsetDateTime confirmedAt) {}
}
