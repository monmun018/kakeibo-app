package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.EvidenceItem;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.ReceiptExtractionResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptPage;
import kakeibo.contexts.receipt.domain.ReceiptPageRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Verification test suite for {@link ReceiptRunExecutionService} in {@code jp-local} mode.
 *
 * <p>Ensures that under the Japanese local KIE profile:
 *
 * <ul>
 *   <li>The secondary LLM/heuristic text parser is strictly bypassed and never called.
 *   <li>Structured model predictions (merchant, date, amount, JPY) are preserved directly.
 *   <li>Evidence bounding boxes are grounded to assets/pages.
 *   <li>Unsupported locale or degraded status does not trigger retry loops or parser fallback.
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class ReceiptRunExecutionJpLocalTest {

    @Mock private ReceiptRunRepository runRepo;
    @Mock private ReceiptAssetRepository assetRepo;
    @Mock private ReceiptPageRepository pageRepo;
    @Mock private ReceiptRunLeaseManager leaseManager;
    @Mock private ReceiptOrchestrationWorker orchestrationWorker;
    @Mock private ReceiptOcrPort ocr;
    @Mock private ReceiptTextParserPort parser;

    private ReceiptRunExecutionService service;

    private UUID receiptId;
    private UUID runId;
    private UUID assetId;
    private UUID pageId;

    @BeforeEach
    void setUp() {
        receiptId = UUID.randomUUID();
        runId = UUID.randomUUID();
        assetId = UUID.randomUUID();
        pageId = UUID.randomUUID();

        service =
                new ReceiptRunExecutionService(
                        runRepo, assetRepo, pageRepo, leaseManager, orchestrationWorker, ocr, parser);
    }

    @Test
    @DisplayName(
            "In jp-local mode, parser is never invoked and structured Schema v2 results are finalized directly")
    void executeRunInJpModeBypassesParserAndPreservesModelPredictions() {
        // Given
        ReceiptRun run = new ReceiptRun();
        run.setId(runId);
        run.setReceiptId(receiptId);
        run.setState(ReceiptRunState.RUNNING);
        run.setStage(ReceiptRunStage.QUEUED);

        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(assetId);
        asset.setReceiptId(receiptId);
        asset.setObjectKey("receipts/asset-1.jpg");
        asset.setFileName("asset-1.jpg");
        asset.setMimeType("image/jpeg");
        asset.setOrdinal(1);

        ReceiptPage page = new ReceiptPage();
        page.setId(pageId);
        page.setReceiptId(receiptId);
        page.setAssetId(assetId);
        page.setPageNumber(1);

        when(leaseManager.tryClaimRun(eq(receiptId), eq(runId), anyString())).thenReturn(true);
        when(runRepo.findById(runId)).thenReturn(Optional.of(run));
        when(leaseManager.updateRunStage(eq(receiptId), eq(runId), anyString(), any()))
                .thenReturn(true);
        when(assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId)).thenReturn(List.of(asset));
        when(pageRepo.findByReceiptIdOrderByReceiptPageOrdinalAsc(receiptId)).thenReturn(List.of(page));

        int evidencePageNumber = 1;
        int evidenceYMin = 100;
        int evidenceXMin = 200;
        int evidenceYMax = 150;
        int evidenceXMax = 500;
        BigDecimal evidenceConfidence = BigDecimal.valueOf(0.95);
        List<EvidenceResult> evidence =
                List.of(
                        new EvidenceResult(
                                "receipts/asset-1.jpg",
                                "merchantName",
                                evidencePageNumber,
                                evidenceYMin,
                                evidenceXMin,
                                evidenceYMax,
                                evidenceXMax,
                                "ローソン",
                                evidenceConfidence));

        OcrProcessingResult ocrResult =
                new OcrProcessingResult(
                        "ローソン\\n2023-11-01\\n合計 850円",
                        null,
                        "{\"merchantName\":{\"value\":\"ローソン\"}}",
                        "ローソン",
                        LocalDate.of(2023, 11, 1),
                        "JPY",
                        null,
                        null,
                        BigDecimal.valueOf(850),
                        List.of(),
                        List.of(),
                        BigDecimal.valueOf(0.95),
                        evidence,
                        "2.0");

        when(ocr.process(any())).thenReturn(ocrResult);
        when(ocr.auditMetadata(any()))
                .thenReturn(new OcrAuditMetadata("jp-local", "ppocr+catboost-kie"));

        // When
        service.executeRun(receiptId, runId);

        // Then: parser must strictly NEVER be called
        verifyNoInteractions(parser);

        // Then: orchestration worker finalizes with Schema v2 extraction result
        ArgumentCaptor<ReceiptExtractionResult> captor =
                ArgumentCaptor.forClass(ReceiptExtractionResult.class);
        verify(orchestrationWorker).finalizeRun(eq(receiptId), anyString(), captor.capture());

        ReceiptExtractionResult finalized = captor.getValue();
        assertThat(finalized.schemaVersion()).isEqualTo("2.0");
        assertThat(finalized.merchantName()).isEqualTo("ローソン");
        assertThat(finalized.transactionDate()).isEqualTo(LocalDate.of(2023, 11, 1));
        assertThat(finalized.totalAmount()).isEqualByComparingTo(BigDecimal.valueOf(850));
        assertThat(finalized.currency()).isEqualTo("JPY");
        assertThat(finalized.engineName()).isEqualTo("ppocr+catboost-kie");
        assertThat(finalized.warnings()).isEmpty();

        // Verify evidence is grounded to the page
        assertThat(finalized.evidence()).hasSize(1);
        EvidenceItem evItem = finalized.evidence().get(0);
        assertThat(evItem.pageId()).isEqualTo(pageId);
        assertThat(evItem.fieldPath()).isEqualTo("merchantName");
        assertThat(evItem.ymin()).isEqualTo(100);
        assertThat(evItem.xmin()).isEqualTo(200);
        assertThat(evItem.ymax()).isEqualTo(150);
        assertThat(evItem.xmax()).isEqualTo(500);
    }

    @Test
    @DisplayName(
            "In jp-local mode, UNSUPPORTED_LOCALE completes run to REVIEW_READY without retry loops or parser call")
    void executeRunInJpModeWhenUnsupportedCompletesWithoutRetry() {
        // Given
        ReceiptRun run = new ReceiptRun();
        run.setId(runId);
        run.setReceiptId(receiptId);
        run.setState(ReceiptRunState.RUNNING);
        run.setStage(ReceiptRunStage.QUEUED);

        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(assetId);
        asset.setReceiptId(receiptId);
        asset.setObjectKey("receipts/vn.jpg");
        asset.setFileName("vn.jpg");
        asset.setMimeType("image/jpeg");
        asset.setOrdinal(1);

        when(leaseManager.tryClaimRun(eq(receiptId), eq(runId), anyString())).thenReturn(true);
        when(runRepo.findById(runId)).thenReturn(Optional.of(run));
        when(leaseManager.updateRunStage(eq(receiptId), eq(runId), anyString(), any()))
                .thenReturn(true);
        when(assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId)).thenReturn(List.of(asset));
        when(pageRepo.findByReceiptIdOrderByReceiptPageOrdinalAsc(receiptId)).thenReturn(List.of());

        OcrProcessingResult unsupportedResult =
                new OcrProcessingResult(
                        "Hóa đơn",
                        null,
                        "{}",
                        null,
                        null,
                        "JPY",
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(new WarningResult("UNSUPPORTED_LOCALE", "Unsupported locale vi-VN")),
                        BigDecimal.ZERO,
                        List.of(),
                        "2.0");

        when(ocr.process(any())).thenReturn(unsupportedResult);
        when(ocr.auditMetadata(any()))
                .thenReturn(new OcrAuditMetadata("jp-local", "ppocr+catboost-kie"));

        // When
        service.executeRun(receiptId, runId);

        // Then: parser must strictly NEVER be called
        verifyNoInteractions(parser);

        // Run must NOT be marked failed (which causes retry storms); it must be finalized to
        // REVIEW_READY
        verify(orchestrationWorker, never()).failRun(any(), any(), any(), any());

        ArgumentCaptor<ReceiptExtractionResult> captor =
                ArgumentCaptor.forClass(ReceiptExtractionResult.class);
        verify(orchestrationWorker).finalizeRun(eq(receiptId), anyString(), captor.capture());

        ReceiptExtractionResult finalized = captor.getValue();
        assertThat(finalized.schemaVersion()).isEqualTo("2.0");
        assertThat(finalized.merchantName()).isNull();
        assertThat(finalized.totalAmount()).isNull();
        assertThat(finalized.warnings())
                .anySatisfy(w -> assertThat(w).contains("UNSUPPORTED_LOCALE: Unsupported locale vi-VN"));
    }

    @Test
    @DisplayName("In legacy mode with Schema v1, parser is invoked normally")
    void executeRunInLegacyModeInvokesParser() {
        // Given
        ReceiptRun run = new ReceiptRun();
        run.setId(runId);
        run.setReceiptId(receiptId);
        run.setState(ReceiptRunState.RUNNING);
        run.setStage(ReceiptRunStage.QUEUED);

        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(assetId);
        asset.setReceiptId(receiptId);
        asset.setObjectKey("receipts/legacy.jpg");
        asset.setFileName("legacy.jpg");
        asset.setMimeType("image/jpeg");
        asset.setOrdinal(1);

        when(leaseManager.tryClaimRun(eq(receiptId), eq(runId), anyString())).thenReturn(true);
        when(runRepo.findById(runId)).thenReturn(Optional.of(run));
        when(leaseManager.updateRunStage(eq(receiptId), eq(runId), anyString(), any()))
                .thenReturn(true);
        when(assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId)).thenReturn(List.of(asset));
        when(pageRepo.findByReceiptIdOrderByReceiptPageOrdinalAsc(receiptId)).thenReturn(List.of());

        OcrProcessingResult legacyOcr =
                new OcrProcessingResult(
                        "LEGACY RECEIPT RAW TEXT",
                        null,
                        "{}",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        BigDecimal.valueOf(0.8),
                        List.of(),
                        "1.0");

        ParsedReceiptResult parsedResult =
                new ParsedReceiptResult(
                        "{}",
                        "{}",
                        "Legacy Merchant",
                        LocalDate.of(2023, 5, 20),
                        "USD",
                        null,
                        null,
                        BigDecimal.valueOf(100),
                        List.of(),
                        List.of(),
                        BigDecimal.valueOf(0.9));

        when(ocr.process(any())).thenReturn(legacyOcr);
        when(ocr.auditMetadata(any())).thenReturn(new OcrAuditMetadata("local", "paddleocr"));
        when(parser.parse(eq("LEGACY RECEIPT RAW TEXT"), any())).thenReturn(parsedResult);

        // When
        service.executeRun(receiptId, runId);

        // Then: parser WAS called
        verify(parser).parse(eq("LEGACY RECEIPT RAW TEXT"), any());

        // Then: finalized result uses parsed fields
        ArgumentCaptor<ReceiptExtractionResult> captor =
                ArgumentCaptor.forClass(ReceiptExtractionResult.class);
        verify(orchestrationWorker).finalizeRun(eq(receiptId), anyString(), captor.capture());

        ReceiptExtractionResult finalized = captor.getValue();
        assertThat(finalized.merchantName()).isEqualTo("Legacy Merchant");
        assertThat(finalized.currency()).isEqualTo("USD");
        assertThat(finalized.totalAmount()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }
}
