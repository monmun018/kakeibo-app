package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

/** JPA entity mapped to the receipts table. */
@Entity
@Table(name = "receipts")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEntity implements Persistable<UUID> {

    @Id private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private ReceiptState state;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "expected_asset_count", nullable = false)
    private Integer expectedAssetCount = 1;

    @Column(name = "active_run_id")
    private UUID activeRunId;

    @Column(name = "current_draft_id")
    private UUID currentDraftId;

    @Column(name = "merchant_summary")
    private String merchantSummary;

    @Column(name = "total_summary")
    private BigDecimal totalSummary;

    @Column(name = "currency_summary", length = 10)
    private String currencySummary;

    @Column(name = "transaction_date_summary")
    private LocalDate transactionDateSummary;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Transient private boolean isNew = true;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    public ReceiptEntity(UUID id, UUID ownerId, ReceiptState state, Long version) {
        this.id = id;
        this.ownerId = ownerId;
        this.state = state;
        this.version = version;
        this.expectedAssetCount = 1;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
        this.isNew = true;
    }
}
