package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Root domain entity representing a business receipt and its upload/review lifecycle. */
@Getter
@Setter
@NoArgsConstructor
public class Receipt {

    private UUID id;
    private UUID ownerId;
    private ReceiptState state;
    private Long version;
    private Integer expectedAssetCount = 1;
    private UUID activeRunId;
    private UUID currentDraftId;
    private String merchantSummary;
    private BigDecimal totalSummary;
    private String currencySummary;
    private LocalDate transactionDateSummary;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public Receipt(UUID id, UUID ownerId, ReceiptState state, Long version) {
        this.id = id;
        this.ownerId = ownerId;
        this.state = state;
        this.version = version;
        this.expectedAssetCount = 1;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }
}
