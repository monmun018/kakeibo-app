package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Editable review draft of extracted receipt fields before confirmation into canonical ledger. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraft {

    private UUID id;
    private UUID receiptId;
    private UUID extractionId;
    private Long version;
    private String merchantName;
    private LocalDate transactionDate;
    private String currency;
    private BigDecimal totalAmount;
    private UUID accountId;
    private UUID categoryId;
    private String note;
    private String validationWarnings = "[]";
    private String status = "ACTIVE";
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    // Transient compatibility fields
    private ReceiptSession receipt;
    private BigDecimal subtotal;
    private BigDecimal tax;
    private BigDecimal confidenceScore;
    private String ocrProvider;
    private String ocrEngine;
    private String parserProvider;
    private String parserModel;
    private String parserPromptVersion;
    private String rawOcrTextRef;
    private String rawAiOutputRef;
    private String itemsJson = "[]";

    public ReceiptDraft(
            UUID id,
            UUID receiptId,
            Long version,
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount) {
        this.id = id;
        this.receiptId = receiptId;
        this.version = version;
        this.merchantName = merchantName;
        this.transactionDate = transactionDate;
        this.currency = currency;
        this.totalAmount = totalAmount;
        this.status = "ACTIVE";
        this.validationWarnings = "[]";
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    public LocalDate getPurchasedAt() {
        return transactionDate;
    }

    public void setPurchasedAt(LocalDate purchasedAt) {
        this.transactionDate = purchasedAt;
    }

    public BigDecimal getTotal() {
        return totalAmount;
    }

    public void setTotal(BigDecimal total) {
        this.totalAmount = total;
    }

    public String getDraftStatus() {
        return status;
    }

    public void setDraftStatus(String draftStatus) {
        this.status = draftStatus;
    }

    public String getWarningsJson() {
        return validationWarnings;
    }

    public void setWarningsJson(String warningsJson) {
        this.validationWarnings = warningsJson != null ? warningsJson : "[]";
    }

    public void setReceipt(ReceiptSession receipt) {
        this.receipt = receipt;
        if (receipt != null && receipt.getId() != null) {
            this.receiptId = receipt.getId();
        }
    }
}
