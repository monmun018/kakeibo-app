package kakeibo.contexts.receipt.infrastructure.ocr;

import java.math.BigDecimal;
import java.util.List;

public interface ImageOcrAdapter {

    ImageOcrResult recognize(byte[] imageBytes, String fileName, String contentType);

    default ImageOcrAuditMetadata auditMetadata() {
        return new ImageOcrAuditMetadata("unknown", "unknown");
    }

    record ImageOcrWarning(String code, String message) {}

    record ImageOcrAuditMetadata(String provider, String engine) {}

    /** One field-level source box returned by an image OCR endpoint. */
    record ImageOcrEvidence(
            String fieldPath,
            int pageNumber,
            Integer ymin,
            Integer xmin,
            Integer ymax,
            Integer xmax,
            String extractedText,
            BigDecimal confidenceScore) {}

    /** OCR text, confidence, warnings and optional source-grounded field evidence. */
    record ImageOcrResult(
            String text,
            BigDecimal confidenceScore,
            List<ImageOcrWarning> warnings,
            List<ImageOcrEvidence> evidence) {

        /** Keeps source compatibility for adapters that only return text. */
        public ImageOcrResult(String text, BigDecimal confidenceScore, List<ImageOcrWarning> warnings) {
            this(text, confidenceScore, warnings, List.of());
        }
    }
}
