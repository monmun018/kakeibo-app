package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Persisted scheduling, retry and fenced-lease state for a manual import run. */
@Entity
@Table(name = "mail_import_runs")
@Getter
@Setter
@NoArgsConstructor
public class MailImportRunEntity {
    @Id private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "range", nullable = false)
    private String range;

    @Column(nullable = false)
    private String status;

    @Column(name = "received_after", nullable = false)
    private OffsetDateTime receivedAfter;

    @Column(name = "received_before", nullable = false)
    private OffsetDateTime receivedBefore;

    @Column(name = "next_page_token")
    private String nextPageToken;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at")
    private OffsetDateTime nextAttemptAt;

    @Column(name = "failure_class")
    private String failureClass;

    @Column(name = "lease_owner")
    private UUID leaseOwner;

    @Column(name = "lease_until")
    private OffsetDateTime leaseUntil;

    @Column(name = "lease_generation", nullable = false)
    private long leaseGeneration;

    @Column(name = "deadline_at", nullable = false)
    private OffsetDateTime deadlineAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
