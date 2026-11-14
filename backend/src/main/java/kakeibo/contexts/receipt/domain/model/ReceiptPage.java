package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Decoded page of a multi-page receipt asset with display dimensions and rotation. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptPage {

    private UUID id;
    private UUID assetId;
    private UUID receiptId;
    private Integer pageNumber;
    private Integer receiptPageOrdinal;
    private String previewKey;
    private Integer width = 1000;
    private Integer height = 1000;
    private Integer transformRotation = 0;
    private OffsetDateTime createdAt;
}
