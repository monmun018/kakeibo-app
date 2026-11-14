package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Execution lifecycle and lease fence of an asynchronous worker run. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptRun {

    private UUID id;
    private UUID receiptId;
    private Integer attempt = 1;
    private ReceiptRunState state;
    private ReceiptRunStage stage;
    private String leaseToken;
    private OffsetDateTime leaseExpiresAt;
    private OffsetDateTime lastHeartbeatAt;
    private String errorCode;
    private String errorMessage;
    private String providerMetadata;
    private OffsetDateTime startedAt;
    private OffsetDateTime finishedAt;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
