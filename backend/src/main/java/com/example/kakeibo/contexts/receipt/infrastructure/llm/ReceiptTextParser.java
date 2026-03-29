package com.example.kakeibo.contexts.receipt.infrastructure.llm;

import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.DraftItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.WarningResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface ReceiptTextParser {

    ParsedReceiptResult parse(String rawText, BigDecimal ocrConfidenceScore);

    default ParserAuditMetadata auditMetadata() {
        return new ParserAuditMetadata("unknown", null, null);
    }

    record ParserAuditMetadata(String provider, String modelName, String promptVersion) {}

    record ParsedReceiptResult(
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
