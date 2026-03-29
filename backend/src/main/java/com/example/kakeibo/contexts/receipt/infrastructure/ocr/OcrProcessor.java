package com.example.kakeibo.contexts.receipt.infrastructure.ocr;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface OcrProcessor {

    OcrProcessingResult process(List<StoredReceiptFile> files);

    default OcrAuditMetadata auditMetadata(List<StoredReceiptFile> files) {
        return new OcrAuditMetadata("unknown", "unknown");
    }

    record StoredReceiptFile(String fileName, String contentType, String objectKey) {}

    record DraftItemResult(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    record WarningResult(String code, String message) {}

    record OcrAuditMetadata(String provider, String engine) {}

    record OcrProcessingResult(
            String rawText,
            String rawLlmOutput,
            String parsedJson,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            List<DraftItemResult> items,
            List<WarningResult> warnings,
            BigDecimal confidenceScore) {}
}
