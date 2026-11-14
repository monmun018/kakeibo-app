package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_DRAFT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_ERROR;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.ProcessingSnapshot;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParserAuditMetadata;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptOcrStates;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.UnprocessableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReceiptJobProcessorTest {

    private static final UUID RECEIPT_ID = UUID.fromString("00000000-0000-7000-8000-000000000031");
    private static final UUID JOB_ID = UUID.fromString("00000000-0000-7000-8000-000000000032");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000033");
    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-7000-8000-000000000034");

    @Mock private ReceiptSessionRepository receiptSessions;
    @Mock private ReceiptJobRepository receiptJobs;
    @Mock private ReceiptDraftRepository receiptDrafts;
    @Mock private ReceiptObjectStoragePort objectStorage;
    @Mock private ReceiptOcrPort ocr;
    @Mock private ReceiptTextParserPort parser;
    @Mock private ReceiptMetricsPort metrics;
    @Mock private ReceiptJsonCodec jsonCodec;
    @Mock private ReceiptAuditTrail auditTrail;
    @Mock private ReceiptEventOutboxPort receiptEvents;
    @Mock private UuidGenerator uuidGenerator;
    @InjectMocks private ReceiptJobProcessor processor;

    @Test
    void turnsQueuedStoredReceiptIntoReviewableDraftAndEmitsReadyEvent() {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setOriginalFileName("receipt.pdf");
        session.setOriginalContentType("application/pdf");
        session.setObjectKey("receipts/original.pdf");
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setId(JOB_ID);
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setQueuedAt(OffsetDateTime.parse("2026-08-12T00:00:00Z"));
        ObservationHandle observation = Mockito.mock(ObservationHandle.class);
        ScopeHandle scope = Mockito.mock(ScopeHandle.class);
        TimerHandle timer = Mockito.mock(TimerHandle.class);
        OcrProcessingResult ocrResult =
                new OcrProcessingResult(
                        "raw",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        new BigDecimal("0.80"));
        ParsedReceiptResult parsed =
                new ParsedReceiptResult(
                        "{}",
                        "{}",
                        "Store",
                        LocalDate.of(2026, 8, 12),
                        "JPY",
                        new BigDecimal("1000"),
                        new BigDecimal("100"),
                        new BigDecimal("1100"),
                        List.of(),
                        List.of(),
                        new BigDecimal("0.90"));
        when(receiptJobs.findForUpdate(JOB_ID)).thenReturn(Optional.of(job));
        when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
        when(metrics.openProcessingObservation(RECEIPT_ID, JOB_ID)).thenReturn(observation);
        when(observation.openScope()).thenReturn(scope);
        when(metrics.startTimer()).thenReturn(timer);
        when(ocr.auditMetadata(any())).thenReturn(new OcrAuditMetadata("remote", "paddle"));
        when(parser.auditMetadata()).thenReturn(new ParserAuditMetadata("gemini", "model", "v1"));
        when(auditTrail.capture(any(), any()))
                .thenReturn(new ProcessingSnapshot("remote", "paddle", "gemini", "model", "v1"));
        when(ocr.process(any())).thenReturn(ocrResult);
        when(parser.parse("raw", new BigDecimal("0.80"))).thenReturn(parsed);
        when(receiptDrafts.findByReceiptId(RECEIPT_ID)).thenReturn(Optional.empty());
        when(jsonCodec.write(any())).thenReturn("[]");
        when(receiptDrafts.save(any()))
                .thenAnswer(invocation -> invocation.getArgument(0, ReceiptDraft.class));
        when(uuidGenerator.generate()).thenReturn(EVENT_ID);

        processor.process(JOB_ID);

        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_READY_FOR_REVIEW);
        assertThat(session.getProcessingStage()).isEqualTo(STAGE_DRAFT_READY);
        assertThat(session.getMerchantPreview()).isEqualTo("Store");
        assertThat(job.getJobStatus()).isEqualTo(JOB_SUCCEEDED);
        assertThat(job.getStage()).isEqualTo(STAGE_DRAFT_READY);

        verify(receiptEvents)
                .appendReadyForReview(
                        argThat(
                                (ReceiptReadyForReviewV1 event) ->
                                        event.eventId().equals(EVENT_ID)
                                                && event.userId().equals(USER_ID)
                                                && event.receiptId().equals(RECEIPT_ID)
                                                && event.occurredAt() != null));
    }

    @Test
    void failedOcrDoesNotEmitReadyEvent() {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setOriginalFileName("receipt.pdf");
        session.setOriginalContentType("application/pdf");
        session.setObjectKey("receipts/original.pdf");
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setId(JOB_ID);
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setQueuedAt(OffsetDateTime.parse("2026-08-12T00:00:00Z"));
        ObservationHandle observation = Mockito.mock(ObservationHandle.class);
        ScopeHandle scope = Mockito.mock(ScopeHandle.class);
        TimerHandle timer = Mockito.mock(TimerHandle.class);

        when(receiptJobs.findForUpdate(JOB_ID)).thenReturn(Optional.of(job));
        when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
        when(metrics.openProcessingObservation(RECEIPT_ID, JOB_ID)).thenReturn(observation);
        when(observation.openScope()).thenReturn(scope);
        when(metrics.startTimer()).thenReturn(timer);
        when(ocr.auditMetadata(any())).thenReturn(new OcrAuditMetadata("remote", "paddle"));
        when(parser.auditMetadata()).thenReturn(new ParserAuditMetadata("gemini", "model", "v1"));
        when(auditTrail.capture(any(), any()))
                .thenReturn(new ProcessingSnapshot("remote", "paddle", "gemini", "model", "v1"));
        when(ocr.process(any()))
                .thenThrow(new ReceiptProcessingException(STAGE_ERROR, "OCR_FAILED", "OCR request failed"));

        processor.process(JOB_ID);

        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_FAILED);
        assertThat(job.getJobStatus())
                .isEqualTo(ReceiptOcrStates.JOB_FAILED);
        verify(receiptEvents, never()).appendReadyForReview(any());
    }

    @Test
    void unprocessableAiResponseDoesNotEmitReadyEvent() {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setOriginalFileName("receipt.pdf");
        session.setOriginalContentType("application/pdf");
        session.setObjectKey("receipts/original.pdf");
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setId(JOB_ID);
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setQueuedAt(OffsetDateTime.parse("2026-08-12T00:00:00Z"));
        ObservationHandle observation = Mockito.mock(ObservationHandle.class);
        ScopeHandle scope = Mockito.mock(ScopeHandle.class);
        TimerHandle timer = Mockito.mock(TimerHandle.class);
        OcrProcessingResult ocrResult =
                new OcrProcessingResult(
                        "raw",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        new BigDecimal("0.80"));

        when(receiptJobs.findForUpdate(JOB_ID)).thenReturn(Optional.of(job));
        when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
        when(metrics.openProcessingObservation(RECEIPT_ID, JOB_ID)).thenReturn(observation);
        when(observation.openScope()).thenReturn(scope);
        when(metrics.startTimer()).thenReturn(timer);
        when(ocr.auditMetadata(any())).thenReturn(new OcrAuditMetadata("remote", "paddle"));
        when(parser.auditMetadata()).thenReturn(new ParserAuditMetadata("gemini", "model", "v1"));
        when(auditTrail.capture(any(), any()))
                .thenReturn(new ProcessingSnapshot("remote", "paddle", "gemini", "model", "v1"));
        when(ocr.process(any())).thenReturn(ocrResult);
        when(parser.parse("raw", new BigDecimal("0.80")))
                .thenThrow(new UnprocessableException("Unprocessable AI response"));

        processor.process(JOB_ID);

        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_FAILED);
        verify(receiptEvents, never()).appendReadyForReview(any());
    }

    @Test
    void terminalDuplicateDeliveryDoesNotEmitReadyEvent() {
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setId(JOB_ID);
        job.setJobStatus(JOB_SUCCEEDED);
        when(receiptJobs.findForUpdate(JOB_ID)).thenReturn(Optional.of(job));

        processor.process(JOB_ID);

        verify(receiptEvents, never()).appendReadyForReview(any());
    }

    @Test
    void selfStructuredOcrBypassesSecondaryAiParser() {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setOriginalFileName("jp-receipt.jpg");
        session.setOriginalContentType("image/jpeg");
        session.setObjectKey("receipts/jp.jpg");
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setId(JOB_ID);
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setQueuedAt(OffsetDateTime.parse("2026-09-14T00:00:00Z"));
        ObservationHandle observation = Mockito.mock(ObservationHandle.class);
        ScopeHandle scope = Mockito.mock(ScopeHandle.class);
        TimerHandle timer = Mockito.mock(TimerHandle.class);

        OcrProcessingResult structuredOcr =
                new OcrProcessingResult(
                        "セブン-イレブン 1280円",
                        null,
                        "{\"merchantName\":{\"value\":\"セブン-イレブン\"}}",
                        "セブン-イレブン",
                        LocalDate.of(2023, 10, 15),
                        "JPY",
                        null,
                        null,
                        new BigDecimal("1280"),
                        List.of(),
                        List.of(),
                        new BigDecimal("0.96"),
                        List.of(),
                        "2.0");

        when(receiptJobs.findForUpdate(JOB_ID)).thenReturn(Optional.of(job));
        when(objectStorage.exists("receipts/jp.jpg")).thenReturn(true);
        when(metrics.openProcessingObservation(RECEIPT_ID, JOB_ID)).thenReturn(observation);
        when(observation.openScope()).thenReturn(scope);
        when(metrics.startTimer()).thenReturn(timer);
        when(ocr.auditMetadata(any()))
                .thenReturn(new OcrAuditMetadata("jp-local", "ppocr+catboost-kie"));
        when(parser.auditMetadata()).thenReturn(new ParserAuditMetadata("none", "none", "none"));
        when(auditTrail.capture(any(), any()))
                .thenReturn(
                        new ProcessingSnapshot("jp-local", "ppocr+catboost-kie", "none", "none", "none"));
        when(ocr.process(any())).thenReturn(structuredOcr);
        when(receiptDrafts.findByReceiptId(RECEIPT_ID)).thenReturn(Optional.empty());
        when(jsonCodec.write(any())).thenReturn("[]");
        when(receiptDrafts.save(any()))
                .thenAnswer(invocation -> invocation.getArgument(0, ReceiptDraft.class));
        when(uuidGenerator.generate()).thenReturn(EVENT_ID);

        processor.process(JOB_ID);

        // Parser must NEVER be called in self-structured Schema v2
        verify(parser, never()).parse(any(), any());
        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_READY_FOR_REVIEW);
        assertThat(session.getMerchantPreview()).isEqualTo("セブン-イレブン");
        assertThat(job.getJobStatus()).isEqualTo(JOB_SUCCEEDED);
    }
}
