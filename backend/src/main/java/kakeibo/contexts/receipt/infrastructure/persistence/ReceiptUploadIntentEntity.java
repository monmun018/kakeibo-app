package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntentStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** JPA entity mapped to the receipt_upload_intents table. */
@Entity
@Table(name = "receipt_upload_intents")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptUploadIntentEntity {

    @Id private UUID id;

    @Column(name = "receipt_id", nullable = false)
    private UUID receiptId;

    @Column(name = "ordinal", nullable = false)
    private Integer ordinal;

    @Column(name = "staging_key", nullable = false, length = 500)
    private String stagingKey;

    @Column(name = "expected_file_name", nullable = false)
    private String expectedFileName;

    @Column(name = "expected_mime_type", nullable = false, length = 100)
    private String expectedMimeType;

    @Column(name = "expected_size_bytes", nullable = false)
    private Long expectedSizeBytes;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ReceiptUploadIntentStatus status = ReceiptUploadIntentStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
