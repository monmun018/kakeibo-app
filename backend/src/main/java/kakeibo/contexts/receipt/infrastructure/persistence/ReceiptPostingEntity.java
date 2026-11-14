package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA entity mapped to the receipt_postings table. */
@Entity
@Table(name = "receipt_postings")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptPostingEntity {

    @Id
    @Column(name = "receipt_id")
    private UUID receiptId;

    @Column(name = "transaction_id", nullable = false, unique = true)
    private UUID transactionId;

    @Column(name = "confirmed_version", nullable = false)
    private Long confirmedVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "confirmed_snapshot", nullable = false, columnDefinition = "jsonb")
    private String confirmedSnapshot;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public ReceiptPostingEntity(
            UUID receiptId, UUID transactionId, Long confirmedVersion, String confirmedSnapshot) {
        this.receiptId = receiptId;
        this.transactionId = transactionId;
        this.confirmedVersion = confirmedVersion;
        this.confirmedSnapshot = confirmedSnapshot;
        this.createdAt = OffsetDateTime.now();
    }
}
