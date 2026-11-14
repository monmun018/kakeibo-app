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

/** Idempotency audit record for a single message within a run. */
@Entity
@Table(name = "mail_import_run_items")
@Getter
@Setter
@NoArgsConstructor
public class MailImportRunItemEntity {
    @Id private UUID id;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(name = "message_fingerprint", nullable = false)
    private String messageFingerprint;

    @Column(nullable = false)
    private String outcome;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
