package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Holds framework-free receipt state across registration, upload, OCR, review and confirmation. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptSession {
    private UUID id;
    private UUID userId;
    private String receiptStatus;
    private String processingStage;
    private String originalFileName;
    private String originalContentType;
    private long originalSizeBytes;
    private String objectKey;
    private String previewObjectKey;
    private String merchantPreview;
    private BigDecimal totalPreview;
    private String currencyPreview;
    private String ocrProvider;
    private String ocrEngine;
    private String parserProvider;
    private String parserModel;
    private String parserPromptVersion;
    private String errorCode;
    private String errorMessage;
    private boolean retryable;
    private OffsetDateTime registrationAt;
    private OffsetDateTime uploadedAt;
    private OffsetDateTime processingStartedAt;
    private OffsetDateTime completedAt;
    private OffsetDateTime confirmedAt;
    private UUID confirmedTransactionId;
    private OffsetDateTime awaitingUploadExpiresAt;
    private OffsetDateTime lastStageUpdatedAt;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
