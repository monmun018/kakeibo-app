package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "receipt_sessions")
public class ReceiptSessionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @Column(name = "receipt_status", nullable = false)
    private String receiptStatus;

    @Column(name = "processing_stage")
    private String processingStage;

    @Column(name = "original_file_name", nullable = false)
    private String originalFileName;

    @Column(name = "original_content_type", nullable = false)
    private String originalContentType;

    @Column(name = "original_size_bytes", nullable = false)
    private long originalSizeBytes;

    @Column(name = "object_key")
    private String objectKey;

    @Column(name = "preview_object_key")
    private String previewObjectKey;

    @Column(name = "merchant_preview")
    private String merchantPreview;

    @Column(name = "total_preview")
    private BigDecimal totalPreview;

    @Column(name = "currency_preview")
    private String currencyPreview;

    @Column(name = "ocr_provider")
    private String ocrProvider;

    @Column(name = "ocr_engine")
    private String ocrEngine;

    @Column(name = "parser_provider")
    private String parserProvider;

    @Column(name = "parser_model")
    private String parserModel;

    @Column(name = "parser_prompt_version")
    private String parserPromptVersion;

    @Column(name = "error_code")
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(nullable = false)
    private boolean retryable;

    @Column(name = "registration_at", nullable = false)
    private OffsetDateTime registrationAt;

    @Column(name = "uploaded_at")
    private OffsetDateTime uploadedAt;

    @Column(name = "processing_started_at")
    private OffsetDateTime processingStartedAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Column(name = "confirmed_at")
    private OffsetDateTime confirmedAt;

    @Column(name = "confirmed_transaction_id")
    private UUID confirmedTransactionId;

    @Column(name = "awaiting_upload_expires_at")
    private OffsetDateTime awaitingUploadExpiresAt;

    @Column(name = "last_stage_updated_at")
    private OffsetDateTime lastStageUpdatedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
