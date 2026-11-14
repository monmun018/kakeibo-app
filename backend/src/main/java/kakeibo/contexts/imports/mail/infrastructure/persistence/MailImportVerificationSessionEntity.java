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

/** Short-lived verification state, kept independently from mail payloads. */
@Entity
@Table(name = "mail_import_verification_sessions")
@Getter
@Setter
@NoArgsConstructor
public class MailImportVerificationSessionEntity {
    @Id private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "message_id")
    private String messageId;

    @Column(name = "message_internal_date")
    private OffsetDateTime messageInternalDate;

    @Column(name = "link_fingerprint")
    private String linkFingerprint;

    @Column(name = "redirect_nonce_hash")
    private String redirectNonceHash;

    @Column(name = "redirect_nonce_expires_at")
    private OffsetDateTime redirectNonceExpiresAt;

    @Column(name = "redirect_nonce_consumed_at")
    private OffsetDateTime redirectNonceConsumedAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "consumed_at")
    private OffsetDateTime consumedAt;

    @Column(name = "terminal_at")
    private OffsetDateTime terminalAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
