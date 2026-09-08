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

/** Decoded page of a multi-page receipt asset with display dimensions and rotation. */
@Entity
@Table(name = "receipt_pages")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptPage {

  @Id private UUID id;

  @Column(name = "asset_id", nullable = false)
  private UUID assetId;

  @Column(name = "receipt_id", nullable = false)
  private UUID receiptId;

  @Column(name = "page_number", nullable = false)
  private Integer pageNumber;

  @Column(name = "receipt_page_ordinal", nullable = false)
  private Integer receiptPageOrdinal;

  @Column(name = "preview_key", length = 500)
  private String previewKey;

  @Column(name = "width", nullable = false)
  private Integer width = 1000;

  @Column(name = "height", nullable = false)
  private Integer height = 1000;

  @Column(name = "transform_rotation", nullable = false)
  private Integer transformRotation = 0;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;
}
