package kakeibo.contexts.ledger.account.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** JPA representation of a durable account source cleanup task. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "account_source_cleanups")
public class AccountSourceCleanupEntity {

    @Id private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AccountSourceCleanupStatus status;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;
}
