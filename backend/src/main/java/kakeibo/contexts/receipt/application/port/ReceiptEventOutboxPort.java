package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;

/**
 * Appends receipt integration and domain events to durable storage owned by an outbound adapter.
 */
public interface ReceiptEventOutboxPort {
    /**
     * Durably appends a job-queued fact; callers rely on the surrounding business transaction for
     * atomicity with receipt state.
     *
     * @param event the queued OCR job facts to persist
     */
    void appendJobQueued(JobQueuedEvent event);

    /**
     * Durably appends a ready-for-review domain fact inside the owning session completion
     * transaction.
     *
     * @param event the versioned receipt ready fact to persist
     */
    void appendReadyForReview(ReceiptReadyForReviewV1 event);

    /** Application-owned facts required to publish a queued OCR job integration event. */
    record JobQueuedEvent(
            UUID jobId,
            UUID receiptId,
            UUID userId,
            String objectKey,
            int attemptNo,
            OffsetDateTime enqueuedAt) {}
}
