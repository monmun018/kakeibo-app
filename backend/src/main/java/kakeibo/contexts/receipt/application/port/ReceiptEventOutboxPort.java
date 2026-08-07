package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Appends receipt integration events to durable storage owned by an outbound adapter. */
public interface ReceiptEventOutboxPort {
  /**
   * Durably appends a job-queued fact; callers rely on the surrounding business transaction for
   * atomicity with receipt state.
   */
  void appendJobQueued(JobQueuedEvent event);

  /** Application-owned facts required to publish a queued OCR job integration event. */
  record JobQueuedEvent(
      UUID jobId,
      UUID receiptId,
      UUID userId,
      String objectKey,
      int attemptNo,
      OffsetDateTime enqueuedAt) {}
}
