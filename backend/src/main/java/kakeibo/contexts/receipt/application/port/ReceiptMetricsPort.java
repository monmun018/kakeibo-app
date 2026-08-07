package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

public interface ReceiptMetricsPort {
  TimerHandle startTimer();

  void recordQueueWait(OffsetDateTime queuedAt, OffsetDateTime startedAt);

  void recordStageDuration(String stage, TimerHandle timer);

  void recordConfirmDuration(TimerHandle timer);

  void recordFailure(String stage, String errorCode);

  ObservationHandle openProcessingObservation(UUID receiptId, UUID jobId);

  ObservationHandle openConfirmObservation(UUID receiptId, UUID draftId);

  interface TimerHandle {}

  interface ObservationHandle {
    void start();

    void addHighCardinality(String key, String value);

    ScopeHandle openScope();

    void stop();
  }

  interface ScopeHandle extends AutoCloseable {
    @Override
    void close();
  }
}
