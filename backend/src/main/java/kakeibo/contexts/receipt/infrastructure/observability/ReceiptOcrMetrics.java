package kakeibo.contexts.receipt.infrastructure.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements framework-neutral receipt measurements with Micrometer timers and observations. */
@Component
@RequiredArgsConstructor
public class ReceiptOcrMetrics implements ReceiptMetricsPort {

    private final MeterRegistry meterRegistry;
    private final ObservationRegistry observationRegistry;

    private Timer.Sample startSample() {
        return Timer.start(meterRegistry);
    }

    @Override
    public TimerHandle startTimer() {
        return new MicrometerTimerHandle(startSample());
    }

    public void recordQueueWait(OffsetDateTime queuedAt, OffsetDateTime startedAt) {
        if (queuedAt == null || startedAt == null || startedAt.isBefore(queuedAt)) {
            return;
        }
        Timer.builder("kakeibo_receipt_ocr_queue_wait")
                .register(meterRegistry)
                .record(Duration.between(queuedAt, startedAt));
    }

    private void recordStageDuration(String stage, Timer.Sample sample) {
        if (sample == null) {
            return;
        }
        sample.stop(
                Timer.builder("kakeibo_receipt_ocr_stage_duration")
                        .tag("stage", normalizeTag(stage))
                        .register(meterRegistry));
    }

    @Override
    public void recordStageDuration(String stage, TimerHandle timer) {
        recordStageDuration(stage, unwrap(timer));
    }

    @Override
    public void recordUploadStageDuration(String stage, TimerHandle timer) {
        Timer.Sample sample = unwrap(timer);
        if (sample == null) {
            return;
        }
        sample.stop(
                Timer.builder("kakeibo_receipt_upload_stage_duration")
                        .tag("stage", normalizeTag(stage))
                        .register(meterRegistry));
    }

    @Override
    public void recordUploadBytes(String stage, long bytes) {
        if (bytes < 0) {
            return;
        }
        DistributionSummary.builder("kakeibo_receipt_upload_bytes")
                .baseUnit("bytes")
                .tag("stage", normalizeTag(stage))
                .register(meterRegistry)
                .record(bytes);
    }

    private void recordConfirmDuration(Timer.Sample sample) {
        if (sample == null) {
            return;
        }
        sample.stop(Timer.builder("kakeibo_receipt_ocr_confirm_duration").register(meterRegistry));
    }

    @Override
    public void recordConfirmDuration(TimerHandle timer) {
        recordConfirmDuration(unwrap(timer));
    }

    public void recordFailure(String stage, String errorCode) {
        Counter.builder("kakeibo_receipt_ocr_failure_total")
                .tag("stage", normalizeTag(stage))
                .tag("error_code", normalizeTag(errorCode))
                .register(meterRegistry)
                .increment();
    }

    @Override
    public ObservationHandle openProcessingObservation(UUID receiptId, UUID jobId) {
        return new MicrometerObservationHandle(createProcessingObservation(receiptId, jobId));
    }

    @Override
    public ObservationHandle openConfirmObservation(UUID receiptId, UUID draftId) {
        return new MicrometerObservationHandle(createConfirmObservation(receiptId, draftId));
    }

    private Observation createProcessingObservation(UUID receiptId, UUID jobId) {
        return Observation.createNotStarted("kakeibo.receipt.ocr.process", observationRegistry)
                .contextualName("receipt-ocr-process")
                .highCardinalityKeyValue("receipt_id", receiptId == null ? "unknown" : receiptId.toString())
                .highCardinalityKeyValue("job_id", jobId == null ? "unknown" : jobId.toString());
    }

    private Observation createConfirmObservation(UUID receiptId, UUID draftId) {
        return Observation.createNotStarted("kakeibo.receipt.ocr.confirm", observationRegistry)
                .contextualName("receipt-ocr-confirm")
                .highCardinalityKeyValue("receipt_id", receiptId == null ? "unknown" : receiptId.toString())
                .highCardinalityKeyValue("draft_id", draftId == null ? "unknown" : draftId.toString());
    }

    /**
     * Ignores handles from another adapter rather than leaking or casting framework types outward.
     */
    private Timer.Sample unwrap(TimerHandle timer) {
        return timer instanceof MicrometerTimerHandle handle ? handle.sample() : null;
    }

    private record MicrometerTimerHandle(Timer.Sample sample) implements TimerHandle {}

    private static final class MicrometerObservationHandle implements ObservationHandle {
        private final Observation observation;

        private MicrometerObservationHandle(Observation observation) {
            this.observation = observation;
        }

        @Override
        public void start() {
            observation.start();
        }

        @Override
        public void addHighCardinality(String key, String value) {
            observation.highCardinalityKeyValue(key, value);
        }

        @Override
        public ScopeHandle openScope() {
            Observation.Scope scope = observation.openScope();
            return scope::close;
        }

        @Override
        public void stop() {
            observation.stop();
        }
    }

    /** Prevents missing diagnostic dimensions from producing null metric tag values. */
    private String normalizeTag(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        return raw;
    }
}
