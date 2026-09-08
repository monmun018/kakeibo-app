package kakeibo.contexts.receipt.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Verified immutable source file uploaded for a receipt and promoted from staging. */
@Entity
@Table(name = "receipt_assets")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptAsset {

  @Id private UUID id;

  @Column(name = "receipt_id", nullable = false)
  private UUID receiptId;

  @Column(name = "ordinal", nullable = false)
  private Integer ordinal;

  @Column(name = "object_key", nullable = false, length = 500)
  private String objectKey;

  @Column(name = "sha256_hash", nullable = false, length = 64)
  private String sha256Hash;

  @Column(name = "mime_type", nullable = false, length = 100)
  private String mimeType;

  @Column(name = "size_bytes", nullable = false)
  private Long sizeBytes;

  @Column(name = "file_name", nullable = false)
  private String fileName;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;
}
