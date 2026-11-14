package kakeibo.contexts.receipt.infrastructure.messaging;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Durable RabbitMQ payload identifying and resuming an asynchronous receipt OCR job. */
public record ReceiptOcrJobQueuedEvent(
    UUID jobId,
    UUID receiptId,
    UUID userId,
    String objectKey,
    int attemptNo,
    OffsetDateTime enqueuedAt) {}
