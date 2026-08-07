package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Holds OCR-derived fields that a user may review and edit before ledger confirmation. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraft {
  private UUID id;
  private UUID receiptId;
  private ReceiptSession receipt;
  private LocalDate purchasedAt;
  private String merchantName;
  private String currency;
  private BigDecimal subtotal;
  private BigDecimal tax;
  private BigDecimal total;
  private UUID categoryId;
  private String warningsJson;
  private String itemsJson;
  private BigDecimal confidenceScore;
  private String ocrProvider;
  private String ocrEngine;
  private String parserProvider;
  private String parserModel;
  private String parserPromptVersion;
  private String rawOcrTextRef;
  private String rawAiOutputRef;
  private String draftStatus;
  private Long version;
  private OffsetDateTime createdAt;
  private OffsetDateTime updatedAt;

  /** Keeps the scalar persistence identity synchronized when associating the owning receipt. */
  public void setReceipt(ReceiptSession receipt) {
    this.receipt = receipt;
    this.receiptId = receipt == null ? null : receipt.getId();
  }
}
