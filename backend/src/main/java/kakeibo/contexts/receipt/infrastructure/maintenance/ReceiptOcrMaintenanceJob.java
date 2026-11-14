package kakeibo.contexts.receipt.infrastructure.maintenance;

import java.time.OffsetDateTime;
import kakeibo.contexts.receipt.application.ReceiptMaintenanceService;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Schedules Receipt raw-payload retention and processing-timeout maintenance. */
@Component
@ConditionalOnProperty(
        name = "receipt.ocr.legacy-maintenance.enabled",
        havingValue = "true",
        matchIfMissing = false)
@RequiredArgsConstructor
public class ReceiptOcrMaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(ReceiptOcrMaintenanceJob.class);

    private final ReceiptMaintenanceService receiptMaintenanceService;
    private final ReceiptOcrProperties properties;

    /** Removes expired raw OCR/parser payloads according to configured retention. */
    @Transactional
    @Scheduled(cron = "${receipt.ocr.cleanup-cron:0 30 2 * * *}")
    public void runCleanup() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusDays(properties.getRetentionDays());
        int updated = receiptMaintenanceService.cleanupRawPayloads(cutoff);
        if (updated > 0) {
            log.info("Receipt OCR cleanup updated {} records", updated);
        }
    }

    /** Marks upload and processing work that exceeded configured deadlines as failed. */
    @Transactional
    @Scheduled(cron = "0 */10 * * * *")
    public void watchdog() {
        int timedOut = receiptMaintenanceService.failTimedOutJobs();
        if (timedOut > 0) {
            log.warn("Receipt OCR watchdog marked {} jobs as failed due to timeout", timedOut);
        }
    }
}
