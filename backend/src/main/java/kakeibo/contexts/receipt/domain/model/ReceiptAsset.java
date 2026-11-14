package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Verified immutable source file uploaded for a receipt and promoted from staging. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptAsset {

    private UUID id;
    private UUID receiptId;
    private Integer ordinal;
    private String objectKey;
    private String sha256Hash;
    private String mimeType;
    private Long sizeBytes;
    private String fileName;
    private OffsetDateTime createdAt;
}
