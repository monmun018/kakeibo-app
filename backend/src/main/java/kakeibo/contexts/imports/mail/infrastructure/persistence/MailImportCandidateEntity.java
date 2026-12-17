package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Reviewable provider transaction candidate with optimistic confirmation fencing. */
@Entity
@Table(name = "mail_import_candidates")
@Getter
@Setter
@NoArgsConstructor
public class MailImportCandidateEntity {
    @Id private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "source_message_id")
    private UUID sourceMessageId;

    @Column(name = "source_message_fingerprint", nullable = false)
    private String sourceMessageFingerprint;

    @Column(nullable = false)
    private String provider;

    @Column(name = "provider_message_type", nullable = false)
    private String providerMessageType;

    @Column(name = "provider_transaction_id", nullable = false)
    private String providerTransactionId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private String currency;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate transactionDate;

    @Column(nullable = false)
    private String merchant;

    @Column(name = "payment_method")
    private String paymentMethod;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "funding_breakdown_json", nullable = false)
    private String fundingBreakdownJson;

    @Column private String note;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "category_suggestion_source")
    private String categorySuggestionSource;

    @Column(name = "category_suggestion_confidence")
    private Double categorySuggestionConfidence;

    @Column(name = "posting_status", nullable = false)
    private String postingStatus;

    @Column(nullable = false)
    private String status;

    @Column(name = "defer_reason")
    private String deferReason;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "confirmation_generation", nullable = false)
    private int confirmationGeneration;

    @Column(name = "active_transaction_id")
    private UUID activeTransactionId;

    @Column(name = "last_confirmed_transaction_id")
    private UUID lastConfirmedTransactionId;

    @Column(name = "discarded_at")
    private OffsetDateTime discardedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
