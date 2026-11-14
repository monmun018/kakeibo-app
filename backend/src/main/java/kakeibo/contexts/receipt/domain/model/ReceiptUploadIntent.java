package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Tracks client direct-to-storage presigned upload intents for an incoming receipt asset. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptUploadIntent {

    private UUID id;
    private UUID receiptId;
    private Integer ordinal;
    private String stagingKey;
    private String expectedFileName;
    private String expectedMimeType;
    private Long expectedSizeBytes;
    private OffsetDateTime expiresAt;
    private OffsetDateTime completedAt;
    private ReceiptUploadIntentStatus status = ReceiptUploadIntentStatus.PENDING;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
