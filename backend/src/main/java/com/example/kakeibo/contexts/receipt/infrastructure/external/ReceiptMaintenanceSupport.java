package com.example.kakeibo.contexts.receipt.infrastructure.external;

import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptParseJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptParseJobRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptRepository;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class ReceiptMaintenanceSupport {

    private static final String RECEIPT_READY = "READY";
    private static final String RECEIPT_FAILED = "FAILED";
    private static final String JOB_RUNNING = "RUNNING";
    private static final String JOB_FAILED = "FAILED";

    private final ReceiptParseJobRepository receiptParseJobRepository;
    private final ReceiptRepository receiptRepository;

    ReceiptMaintenanceSupport(
            ReceiptParseJobRepository receiptParseJobRepository,
            ReceiptRepository receiptRepository) {
        this.receiptParseJobRepository = receiptParseJobRepository;
        this.receiptRepository = receiptRepository;
    }

    int cleanupRawPayloads(OffsetDateTime cutoff) {
        int updatedJobs = receiptParseJobRepository.clearRawOutputOlderThan(cutoff);
        List<ReceiptEntity> oldReceipts = receiptRepository.findByStatusAndUpdatedAtBefore(RECEIPT_READY, cutoff);
        for (ReceiptEntity receipt : oldReceipts) {
            receipt.setOcrText(null);
            receipt.setUpdatedAt(OffsetDateTime.now());
        }
        receiptRepository.saveAll(oldReceipts);
        return updatedJobs + oldReceipts.size();
    }

    int failTimedOutJobs(OffsetDateTime cutoff) {
        List<ReceiptParseJobEntity> timedOut = receiptParseJobRepository.findByStatusAndStartedAtBefore(JOB_RUNNING, cutoff);
        if (timedOut.isEmpty()) {
            return 0;
        }
        OffsetDateTime now = OffsetDateTime.now();
        for (ReceiptParseJobEntity job : timedOut) {
            job.setStatus(JOB_FAILED);
            job.setStage(job.getStage() == null ? ReceiptProcessingProgress.STAGE_FAILED : job.getStage());
            job.setErrorCode(ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
            job.setErrorMessage("Processing timeout");
            job.setFinishedAt(now);
            ReceiptEntity receipt = job.getReceipt();
            receipt.setStatus(RECEIPT_FAILED);
            receipt.setUpdatedAt(now);
            receiptRepository.save(receipt);
        }
        receiptParseJobRepository.saveAll(timedOut);
        return timedOut.size();
    }
}
