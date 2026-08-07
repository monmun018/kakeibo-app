package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

public interface ReceiptEventOutboxPort {
  void appendJobQueued(JobQueuedEvent event);

  record JobQueuedEvent(
      UUID jobId,
      UUID receiptId,
      UUID userId,
      String objectKey,
      int attemptNo,
      OffsetDateTime enqueuedAt) {}
}
