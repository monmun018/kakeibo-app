package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Records receipt-processing measurements without leaking an observability framework inward. */
public interface ReceiptMetricsPort {
    /** Starts an opaque duration measurement owned by the metrics adapter. */
    TimerHandle startTimer();

    /** Records queue latency when both timestamps form a valid non-negative interval. */
    void recordQueueWait(OffsetDateTime queuedAt, OffsetDateTime startedAt);

    /** Completes a timer against the named processing stage. */
    void recordStageDuration(String stage, TimerHandle timer);

    /** Completes a timer against the named upload pipeline stage, kept separate from OCR stages. */
    default void recordUploadStageDuration(String stage, TimerHandle timer) {}

    /** Records payload byte size for the named upload stage. */
    default void recordUploadBytes(String stage, long bytes) {}

    /** Completes a timer for the synchronous confirmation workflow. */
    void recordConfirmDuration(TimerHandle timer);

    /** Increments a failure measurement using bounded stage and error-code dimensions. */
    void recordFailure(String stage, String errorCode);

    /** Creates an observation for one OCR job without starting it. */
    ObservationHandle openProcessingObservation(UUID receiptId, UUID jobId);

    /** Creates an observation for one draft confirmation without starting it. */
    ObservationHandle openConfirmObservation(UUID receiptId, UUID draftId);

    /** Opaque duration sample that prevents application code from depending on Micrometer. */
    interface TimerHandle {}

    /** Framework-neutral lifecycle for a trace observation. */
    interface ObservationHandle {
        /** Starts the observation. */
        void start();

        /** Attaches diagnostic context that must not be used as a bounded metric tag. */
        void addHighCardinality(String key, String value);

        /** Makes the observation current until the returned scope is closed. */
        ScopeHandle openScope();

        /** Stops and publishes the observation. */
        void stop();
    }

    /** Auto-closeable observation scope used by try-with-resources. */
    interface ScopeHandle extends AutoCloseable {
        @Override
        void close();
    }
}
