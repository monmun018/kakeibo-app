package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** JPA entity mapped to the receipt_evidence table. */
@Entity
@Table(name = "receipt_evidence")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEvidenceEntity {

    @Id private UUID id;

    @Column(name = "extraction_id", nullable = false)
    private UUID extractionId;

    @Column(name = "receipt_id", nullable = false)
    private UUID receiptId;

    @Column(name = "page_id")
    private UUID pageId;

    @Column(name = "field_path", nullable = false, length = 120)
    private String fieldPath;

    @Column(name = "box_ymin", nullable = false)
    private Integer boxYmin;

    @Column(name = "box_xmin", nullable = false)
    private Integer boxXmin;

    @Column(name = "box_ymax", nullable = false)
    private Integer boxYmax;

    @Column(name = "box_xmax", nullable = false)
    private Integer boxXmax;

    @Column(name = "extracted_text")
    private String extractedText;

    @Column(name = "confidence_score")
    private BigDecimal confidenceScore;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
