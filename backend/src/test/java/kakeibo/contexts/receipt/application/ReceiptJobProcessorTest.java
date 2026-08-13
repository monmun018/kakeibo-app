package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_DRAFT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.ProcessingSnapshot;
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
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReceiptJobProcessorTest {

  @Mock private ReceiptSessionRepository receiptSessions;
  @Mock private ReceiptJobRepository receiptJobs;
  @Mock private ReceiptDraftRepository receiptDrafts;
  @Mock private ReceiptObjectStoragePort objectStorage;
  @Mock private ReceiptOcrPort ocr;
  @Mock private ReceiptTextParserPort parser;
  @Mock private ReceiptMetricsPort metrics;
  @Mock private ReceiptJsonCodec jsonCodec;
  @Mock private ReceiptAuditTrail auditTrail;
  @InjectMocks private ReceiptJobProcessor processor;

  @Test
  void turnsQueuedStoredReceiptIntoReviewableDraft() {
    UUID receiptId = UUID.fromString("00000000-0000-7000-8000-000000000031");
    UUID jobId = UUID.fromString("00000000-0000-7000-8000-000000000032");
    ReceiptSession session = new ReceiptSession();
    session.setId(receiptId);
    session.setUserId(UUID.fromString("00000000-0000-7000-8000-000000000033"));
    session.setReceiptStatus(STATUS_PROCESSING);
    session.setOriginalFileName("receipt.pdf");
    session.setOriginalContentType("application/pdf");
    session.setObjectKey("receipts/original.pdf");
    ReceiptProcessingJob job = new ReceiptProcessingJob();
    job.setId(jobId);
    job.setReceipt(session);
    job.setJobStatus(JOB_QUEUED);
    job.setQueuedAt(OffsetDateTime.parse("2026-08-12T00:00:00Z"));
    ObservationHandle observation = org.mockito.Mockito.mock(ObservationHandle.class);
    ScopeHandle scope = org.mockito.Mockito.mock(ScopeHandle.class);
    TimerHandle timer = org.mockito.Mockito.mock(TimerHandle.class);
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
    when(receiptJobs.findForUpdate(jobId)).thenReturn(Optional.of(job));
    when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
    when(metrics.openProcessingObservation(receiptId, jobId)).thenReturn(observation);
    when(observation.openScope()).thenReturn(scope);
    when(metrics.startTimer()).thenReturn(timer);
    when(ocr.auditMetadata(any())).thenReturn(new OcrAuditMetadata("remote", "paddle"));
    when(parser.auditMetadata()).thenReturn(new ParserAuditMetadata("gemini", "model", "v1"));
    when(auditTrail.capture(any(), any()))
        .thenReturn(new ProcessingSnapshot("remote", "paddle", "gemini", "model", "v1"));
    when(ocr.process(any())).thenReturn(ocrResult);
    when(parser.parse("raw", new BigDecimal("0.80"))).thenReturn(parsed);
    when(receiptDrafts.findByReceiptId(receiptId)).thenReturn(Optional.empty());
    when(jsonCodec.write(any())).thenReturn("[]");
    when(receiptDrafts.save(any()))
        .thenAnswer(invocation -> invocation.getArgument(0, ReceiptDraft.class));

    processor.process(jobId);

    assertThat(session.getReceiptStatus()).isEqualTo(STATUS_READY_FOR_REVIEW);
    assertThat(session.getProcessingStage()).isEqualTo(STAGE_DRAFT_READY);
    assertThat(session.getMerchantPreview()).isEqualTo("Store");
    assertThat(job.getJobStatus()).isEqualTo(JOB_SUCCEEDED);
    assertThat(job.getStage()).isEqualTo(STAGE_DRAFT_READY);
  }
}
