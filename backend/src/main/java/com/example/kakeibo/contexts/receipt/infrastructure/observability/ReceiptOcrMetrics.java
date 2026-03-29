package com.example.kakeibo.contexts.receipt.infrastructure.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReceiptOcrMetrics {

    private final MeterRegistry meterRegistry;
    private final ObservationRegistry observationRegistry;

    public Timer.Sample startSample() {
        return Timer.start(meterRegistry);
    }

    public void recordQueueWait(OffsetDateTime queuedAt, OffsetDateTime startedAt) {
        if (queuedAt == null || startedAt == null || startedAt.isBefore(queuedAt)) {
            return;
        }
        Timer.builder("kakeibo_receipt_ocr_queue_wait")
                .register(meterRegistry)
                .record(Duration.between(queuedAt, startedAt));
    }

    public void recordStageDuration(String stage, Timer.Sample sample) {
        if (sample == null) {
            return;
        }
        sample.stop(Timer.builder("kakeibo_receipt_ocr_stage_duration")
                .tag("stage", normalizeTag(stage))
                .register(meterRegistry));
    }

    public void recordConfirmDuration(Timer.Sample sample) {
        if (sample == null) {
            return;
        }
        sample.stop(Timer.builder("kakeibo_receipt_ocr_confirm_duration")
                .register(meterRegistry));
    }

    public void recordFailure(String stage, String errorCode) {
        Counter.builder("kakeibo_receipt_ocr_failure_total")
                .tag("stage", normalizeTag(stage))
                .tag("error_code", normalizeTag(errorCode))
                .register(meterRegistry)
                .increment();
    }

    public Observation startProcessingObservation(UUID receiptId, UUID jobId) {
        return Observation.createNotStarted("kakeibo.receipt.ocr.process", observationRegistry)
                .contextualName("receipt-ocr-process")
                .highCardinalityKeyValue("receipt_id", receiptId == null ? "unknown" : receiptId.toString())
                .highCardinalityKeyValue("job_id", jobId == null ? "unknown" : jobId.toString());
    }

    public Observation startConfirmObservation(UUID receiptId, UUID draftId) {
        return Observation.createNotStarted("kakeibo.receipt.ocr.confirm", observationRegistry)
                .contextualName("receipt-ocr-confirm")
                .highCardinalityKeyValue("receipt_id", receiptId == null ? "unknown" : receiptId.toString())
                .highCardinalityKeyValue("draft_id", draftId == null ? "unknown" : draftId.toString());
    }

    private String normalizeTag(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        return raw;
    }
}
