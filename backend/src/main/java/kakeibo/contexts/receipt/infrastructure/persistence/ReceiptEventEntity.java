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

/** JPA entity mapped to the receipt_events table. */
@Entity
@Table(name = "receipt_events")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEventEntity {

    @Id private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "sequence", nullable = false)
    private Long sequence;

    @Column(name = "receipt_id", nullable = false)
    private UUID receiptId;

    @Column(name = "aggregate_version", nullable = false)
    private Long aggregateVersion;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public ReceiptEventEntity(
            UUID id,
            UUID ownerId,
            Long sequence,
            UUID receiptId,
            Long aggregateVersion,
            String eventType,
            String payload) {
        this.id = id;
        this.ownerId = ownerId;
        this.sequence = sequence;
        this.receiptId = receiptId;
        this.aggregateVersion = aggregateVersion;
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = OffsetDateTime.now();
    }
}
