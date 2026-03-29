package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "receipt_processing_jobs")
public class ReceiptProcessingJobEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_id", nullable = false)
    private ReceiptSessionEntity receipt;

    @Column(name = "job_status", nullable = false)
    private String jobStatus;

    @Column(nullable = false)
    private String stage;

    @Column(name = "attempt_no", nullable = false)
    private int attemptNo;

    @Column(name = "stage_attempt", nullable = false)
    private int stageAttempt;

    @Column(name = "queue_message_id")
    private String queueMessageId;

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

    @Column(name = "queued_at", nullable = false)
    private OffsetDateTime queuedAt;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @Column(name = "last_heartbeat_at")
    private OffsetDateTime lastHeartbeatAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
