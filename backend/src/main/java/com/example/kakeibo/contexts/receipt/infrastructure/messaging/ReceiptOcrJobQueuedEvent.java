package com.example.kakeibo.contexts.receipt.infrastructure.messaging;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ReceiptOcrJobQueuedEvent(
        UUID jobId,
        UUID receiptId,
        UUID userId,
        String objectKey,
        int attemptNo,
        OffsetDateTime enqueuedAt) {
}
