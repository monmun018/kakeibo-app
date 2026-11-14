package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReceiptMaintenanceServiceTest {

    @Mock private ReceiptSessionRepository receiptSessions;
    @Mock private ReceiptJobRepository receiptJobs;
    @Mock private ReceiptDraftRepository receiptDrafts;
    @Mock private ReceiptObjectStoragePort objectStorage;
    @Mock private ReceiptProcessingPolicy configuration;
    @Mock private ReceiptMetricsPort metrics;
    @InjectMocks private ReceiptMaintenanceService maintenance;

    @Test
    void deletesExpiredRawPayloadsAndClearsReferences() {
        OffsetDateTime cutoff = OffsetDateTime.parse("2026-08-01T00:00:00Z");
        ReceiptDraft draft = new ReceiptDraft();
        draft.setRawOcrTextRef("raw/ocr.txt");
        draft.setRawAiOutputRef("raw/ai.json");
        when(receiptDrafts.findWithRawPayloadsBefore(cutoff)).thenReturn(List.of(draft));

        int cleaned = maintenance.cleanupRawPayloads(cutoff);

        assertThat(cleaned).isOne();
        assertThat(draft.getRawOcrTextRef()).isNull();
        assertThat(draft.getRawAiOutputRef()).isNull();
        verify(objectStorage).delete("raw/ocr.txt");
        verify(objectStorage).delete("raw/ai.json");
        verify(receiptDrafts).saveAll(List.of(draft));
    }

    @Test
    void failsExpiredUploadSessionWithStableErrorCode() {
        ReceiptSession session = new ReceiptSession();
        session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
        when(receiptSessions.findExpiredAwaitingUpload(any())).thenReturn(List.of(session));
        when(receiptJobs.findQueuedTimedOut(any())).thenReturn(List.of());
        when(receiptJobs.findRunningTimedOut(any())).thenReturn(List.of());
        when(configuration.queuedTimeoutMinutes()).thenReturn(10);
        when(configuration.processingTimeoutMinutes()).thenReturn(20);

        int failed = maintenance.failTimedOutJobs();

        assertThat(failed).isOne();
        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_FAILED);
        assertThat(session.getErrorCode()).isEqualTo(ERROR_AWAITING_UPLOAD_TIMEOUT);
    }
}
