package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Grounded bounding box coordinate evidence linking an extracted field to its source page. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEvidence {

    private UUID id;
    private UUID extractionId;
    private UUID receiptId;
    private UUID pageId;
    private String fieldPath;
    private Integer boxYmin;
    private Integer boxXmin;
    private Integer boxYmax;
    private Integer boxXmax;
    private String extractedText;
    private BigDecimal confidenceScore;
    private OffsetDateTime createdAt;
}
