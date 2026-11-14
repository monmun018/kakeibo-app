package kakeibo.contexts.receipt.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.DraftItemResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult;

/** Converts raw OCR text into structured receipt fields without exposing an LLM implementation. */
public interface ReceiptTextParserPort {
    /** Parses OCR text and carries forward confidence when deriving structured draft fields. */
    ParsedReceiptResult parse(String rawText, BigDecimal ocrConfidenceScore);

    /** Describes the parser provider, model and prompt version used for audit attribution. */
    default ParserAuditMetadata auditMetadata() {
        return new ParserAuditMetadata("unknown", null, null);
    }

    /** Parser identity captured with a draft for reproducibility and troubleshooting. */
    record ParserAuditMetadata(String provider, String modelName, String promptVersion) {}

    /** Structured parser output used to persist a reviewable receipt draft. */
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
