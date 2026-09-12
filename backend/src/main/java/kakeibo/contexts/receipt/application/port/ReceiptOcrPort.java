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
      List<EvidenceResult> evidence) {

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
          List.of());
    }
  }
}
