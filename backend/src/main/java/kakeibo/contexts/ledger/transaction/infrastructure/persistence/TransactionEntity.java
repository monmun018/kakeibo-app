package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** JPA entity storing persisted ledger transactions with optimistic locking and soft-delete support. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "transactions")
public class TransactionEntity {
    @jakarta.persistence.Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Id private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false)
    private AccountEntity account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_account_id")
    private AccountEntity toAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private CategoryEntity category;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(name = "type")
    private String type;

    @Column(nullable = false)
    private String currency;

    @Column(name = "txn_date", nullable = false)
    private LocalDate txnDate;

    @Column(name = "note")
    private String note;

    @Column(name = "counterparty_name")
    private String counterpartyName;

    @Column(name = "posting_status", nullable = false)
    private String postingStatus = "posted";

    @Column(name = "is_user_edited", nullable = false)
    private boolean userEdited;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "origin_kind", length = 64)
    private String originKind = "regular";

    @Column(name = "origin_account_id")
    private UUID originAccountId;

    @Column(name = "origin_account_name", length = 100)
    private String originAccountName;

    @Column(name = "origin_transfer_direction", length = 16)
    private String originTransferDirection;

    @Column(name = "origin_operation_id")
    private UUID originOperationId;

    @Column(name = "origin_converted_at")
    private OffsetDateTime originConvertedAt;

    /** Applies the storage default to normal transactions and legacy backup rows. */
    public void setOriginKind(String originKind) {
        this.originKind = originKind == null ? "regular" : originKind;
    }
}
