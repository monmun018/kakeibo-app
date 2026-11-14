package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/** JPA entity mapped to the receipt_drafts table. */
@Entity
@Table(name = "receipt_drafts")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraftEntity implements Persistable<UUID> {

    @Id private UUID id;

    @Column(name = "receipt_id", nullable = false, unique = true)
    private UUID receiptId;

    @Column(name = "extraction_id")
    private UUID extractionId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "merchant_name")
    private String merchantName;

    @Column(name = "transaction_date")
    private LocalDate transactionDate;

    @Column(name = "currency", length = 10)
    private String currency;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "note")
    private String note;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "validation_warnings", nullable = false, columnDefinition = "jsonb")
    private String validationWarnings = "[]";

    @Column(name = "status", nullable = false, length = 32)
    private String status = "ACTIVE";

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Transient private boolean isNew = true;

    // Transient compatibility fields for legacy mappers
    @Transient private ReceiptSessionEntity receipt;
    @Transient private BigDecimal subtotal;
    @Transient private BigDecimal tax;
    @Transient private BigDecimal confidenceScore;
    @Transient private String ocrProvider;
    @Transient private String ocrEngine;
    @Transient private String parserProvider;
    @Transient private String parserModel;
    @Transient private String parserPromptVersion;
    @Transient private String rawOcrTextRef;
    @Transient private String rawAiOutputRef;
    @Transient private String itemsJson = "[]";

    public ReceiptSessionEntity getReceipt() {
        return receipt;
    }

    public void setReceipt(ReceiptSessionEntity receipt) {
        this.receipt = receipt;
        if (receipt != null && receipt.getId() != null) {
            this.receiptId = receipt.getId();
        }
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

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    public ReceiptDraftEntity(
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
        this.isNew = true;
    }
}
