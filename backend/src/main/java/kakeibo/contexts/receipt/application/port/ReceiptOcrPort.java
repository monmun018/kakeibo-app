package kakeibo.contexts.receipt.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Converts stored receipt files into normalized OCR facts owned by the application layer. */
public interface ReceiptOcrPort {
    /** Processes all files in one receipt attempt and returns a combined, normalized result. */
    OcrProcessingResult process(List<StoredReceiptFile> files);

    /** Describes the provider and engine expected to process the supplied files. */
    default OcrAuditMetadata auditMetadata(List<StoredReceiptFile> files) {
        return new OcrAuditMetadata("unknown", "unknown");
    }

    /**
     * Indicates whether this OCR engine implementation performs self-contained end-to-end extraction
     * without requiring secondary LLM/heuristic parsing.
     *
     * @return {@code true} if the engine produces final structured fields directly
     */
    default boolean isSelfStructured() {
        return false;
    }

    /** Identifies an immutable stored input without exposing storage implementation details. */
    record StoredReceiptFile(String fileName, String contentType, String objectKey) {}

    /** Normalized line item extracted from a receipt. */
    record DraftItemResult(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    /** Machine-readable warning produced while extracting receipt data. */
    record WarningResult(String code, String message) {}

    /** Provider identity captured for processing audit and troubleshooting. */
    record OcrAuditMetadata(String provider, String engine) {}

    /** Grounding emitted by OCR with its immutable source asset and page identity. */
    record EvidenceResult(
            String sourceObjectKey,
            String fieldPath,
            int pageNumber,
            Integer ymin,
            Integer xmin,
            Integer ymax,
            Integer xmax,
            String extractedText,
            BigDecimal confidenceScore) {}

    /** Complete OCR output used to build a reviewable receipt draft. */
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
            BigDecimal confidenceScore,
            List<EvidenceResult> evidence,
            String schemaVersion) {

        /**
         * Determines whether this processing result already contains self-contained structured data
         * under Schema v2.
         *
         * @return {@code true} if schema version is 2.0 or higher
         */
        public boolean isStructured() {
            return "2.0".equals(schemaVersion);
        }

        /**
         * Keeps source compatibility for processors that provide evidence but default schema version.
         */
        public OcrProcessingResult(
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
                BigDecimal confidenceScore,
                List<EvidenceResult> evidence) {
            this(
                    rawText,
                    rawLlmOutput,
                    parsedJson,
                    merchantName,
                    purchasedAt,
                    currency,
                    subtotal,
                    tax,
                    total,
                    items,
                    warnings,
                    confidenceScore,
                    evidence,
                    "1.0");
        }

        /** Keeps source compatibility for processors that have no grounding output. */
        public OcrProcessingResult(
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
                BigDecimal confidenceScore) {
            this(
                    rawText,
                    rawLlmOutput,
                    parsedJson,
                    merchantName,
                    purchasedAt,
                    currency,
                    subtotal,
                    tax,
                    total,
                    items,
                    warnings,
                    confidenceScore,
                    List.of(),
                    "1.0");
        }
    }
}
