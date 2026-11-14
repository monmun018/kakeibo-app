package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Represents one retryable execution attempt of the receipt-processing state machine. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptProcessingJob {
    private UUID id;
    private UUID receiptId;
    private ReceiptSession receipt;
    private String jobStatus;
    private String stage;
    private int attemptNo;
    private int stageAttempt;
    private String queueMessageId;
    private String ocrProvider;
    private String ocrEngine;
    private String parserProvider;
    private String parserModel;
    private String parserPromptVersion;
    private String errorCode;
    private String errorMessage;
    private boolean retryable;
    private OffsetDateTime queuedAt;
    private OffsetDateTime startedAt;
    private OffsetDateTime finishedAt;
    private OffsetDateTime lastHeartbeatAt;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    /** Keeps the scalar persistence identity synchronized when associating the owning receipt. */
    public void setReceipt(ReceiptSession receipt) {
        this.receipt = receipt;
        this.receiptId = receipt == null ? null : receipt.getId();
    }
}
