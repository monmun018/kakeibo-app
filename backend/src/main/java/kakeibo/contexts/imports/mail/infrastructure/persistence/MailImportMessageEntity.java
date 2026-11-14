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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Minimal audit metadata for an imported message; it deliberately excludes mail content. */
@Entity
@Table(name = "mail_import_messages")
@Getter
@Setter
@NoArgsConstructor
public class MailImportMessageEntity {
    @Id private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "external_message_id", nullable = false)
    private String externalMessageId;

    @Column(name = "message_fingerprint", nullable = false)
    private String messageFingerprint;

    @Column(name = "internal_date", nullable = false)
    private OffsetDateTime internalDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "normalized_recipients_json", nullable = false)
    private String normalizedRecipientsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "authentication_evidence_json", nullable = false)
    private String authenticationEvidenceJson;

    @Column(nullable = false)
    private String outcome;

    @Column(name = "failure_code")
    private String failureCode;

    @Column(name = "audit_expires_at", nullable = false)
    private OffsetDateTime auditExpiresAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
