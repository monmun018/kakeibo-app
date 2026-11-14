package kakeibo.contexts.ledger.account.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** JPA entity representing an executed account safe-deletion operation receipt. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "account_deletion_operations")
public class AccountDeletionOperationEntity
        implements org.springframework.data.domain.Persistable<UUID> {

    /**
     * Receipts are append-only: an operation ID collision must fail instead of replacing ownership.
     */
    @Override
    @jakarta.persistence.Transient
    public boolean isNew() {
        return true;
    }

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "preview_revision", nullable = false, length = 64)
    private String previewRevision;

    @Column(name = "transfer_policy", nullable = false, length = 32)
    private String transferPolicy;

    @Column(name = "backup_job_id")
    private UUID backupJobId;

    @Column(name = "backup_acknowledged_at")
    private OffsetDateTime backupAcknowledgedAt;

    @Column(name = "backup_skipped_at")
    private OffsetDateTime backupSkippedAt;

    @Column(name = "counts_json", nullable = false, columnDefinition = "text")
    private String countsJson;

    @Column(name = "completed_at", nullable = false)
    private OffsetDateTime completedAt;
}
