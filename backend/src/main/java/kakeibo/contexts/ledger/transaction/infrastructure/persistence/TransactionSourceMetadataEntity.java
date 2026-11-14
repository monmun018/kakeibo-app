package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** JPA entity storing import provenance, deduplication keys, and source-mode metadata for a transaction. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "transaction_source_metadata")
public class TransactionSourceMetadataEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id", nullable = false)
    private TransactionEntity transaction;

    @Column(name = "source_type", nullable = false)
    private String sourceType;

    @Column(name = "provider")
    private String provider;

    @Column(name = "provider_account_ref")
    private String providerAccountRef;

    @Column(name = "provider_transaction_id")
    private String providerTransactionId;

    @Column(name = "provider_pending_id")
    private String providerPendingId;

    @Column(name = "import_session_id")
    private UUID importSessionId;

    @Column(name = "source_file_hash")
    private String sourceFileHash;

    @Column(name = "source_row_hash")
    private String sourceRowHash;

    @Column(name = "dedupe_key")
    private String dedupeKey;

    @Column(name = "raw_payload_json", columnDefinition = "TEXT")
    private String rawPayloadJson;

    @Column(name = "first_seen_at", nullable = false)
    private OffsetDateTime firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private OffsetDateTime lastSeenAt;

    @Column(name = "provider_code")
    private Short providerCode;

    @Column(name = "source_document_ref", length = 64)
    private String sourceDocumentRef;

    @Column(name = "source_mode")
    private Short sourceMode;
}
