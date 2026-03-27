package com.example.kakeibo.contexts.receipt.infrastructure.maintenance;

import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import java.time.OffsetDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ReceiptOcrMaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(ReceiptOcrMaintenanceJob.class);

    private final ReceiptOcrApplicationService receiptOcrApplicationService;
    private final ReceiptOcrProperties properties;

    public ReceiptOcrMaintenanceJob(ReceiptOcrApplicationService receiptOcrApplicationService, ReceiptOcrProperties properties) {
        this.receiptOcrApplicationService = receiptOcrApplicationService;
        this.properties = properties;
    }

    @Transactional
    @Scheduled(cron = "${receipt.ocr.cleanup-cron:0 30 2 * * *}")
    public void runCleanup() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusDays(properties.getRetentionDays());
        int updated = receiptOcrApplicationService.cleanupRawPayloads(cutoff);
        if (updated > 0) {
            log.info("Receipt OCR cleanup updated {} records", updated);
        }
    }

    @Transactional
    @Scheduled(cron = "0 */10 * * * *")
    public void watchdog() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusMinutes(properties.getProcessingTimeoutMinutes());
        int timedOut = receiptOcrApplicationService.failTimedOutJobs(cutoff);
        if (timedOut > 0) {
            log.warn("Receipt OCR watchdog marked {} jobs as failed due to timeout", timedOut);
        }
    }
}
