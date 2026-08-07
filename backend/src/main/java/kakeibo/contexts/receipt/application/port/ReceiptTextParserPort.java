package kakeibo.contexts.receipt.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.DraftItemResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult;

public interface ReceiptTextParserPort {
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
