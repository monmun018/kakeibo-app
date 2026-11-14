package kakeibo.contexts.receipt.application;

import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.EvidenceItem;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.ExtractedItem;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.ReceiptExtractionResult;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.RunLeaseFencedException;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.DraftItemResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptPage;
import kakeibo.contexts.receipt.domain.ReceiptPageRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.platform.id.UuidGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Executes document understanding and OCR pipelines for a claimed {@link ReceiptRun}, driving the
 * execution through leased worker stages and finalizing draft persistence under heartbeat and fence
 * guards.
 */
@Service
public class ReceiptRunExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptRunExecutionService.class);
    private static final long HEARTBEAT_INITIAL_DELAY_SECONDS = 20;
    private static final long HEARTBEAT_INTERVAL_SECONDS = 20;
    private static final int HEARTBEAT_POOL_SIZE = 1;

    private final ReceiptRunRepository runRepo;
    private final ReceiptAssetRepository assetRepo;
    private final ReceiptPageRepository pageRepo;
    private final ReceiptRunLeaseManager leaseManager;
    private final ReceiptOrchestrationWorker orchestrationWorker;
    private final ReceiptOcrPort ocr;
    private final ReceiptTextParserPort parser;
    private final ScheduledExecutorService heartbeatScheduler;

    public ReceiptRunExecutionService(
            ReceiptRunRepository runRepo,
            ReceiptAssetRepository assetRepo,
            ReceiptPageRepository pageRepo,
            ReceiptRunLeaseManager leaseManager,
            ReceiptOrchestrationWorker orchestrationWorker,
            ReceiptOcrPort ocr,
            ReceiptTextParserPort parser) {
        this.runRepo = runRepo;
        this.assetRepo = assetRepo;
        this.pageRepo = pageRepo;
        this.leaseManager = leaseManager;
        this.orchestrationWorker = orchestrationWorker;
        this.ocr = ocr;
        this.parser = parser;
        this.heartbeatScheduler =
                Executors.newScheduledThreadPool(
                        HEARTBEAT_POOL_SIZE,
                        r -> {
                            Thread t = new Thread(r, "receipt-run-heartbeat");
                            t.setDaemon(true);
                            return t;
                        });
    }

    /** Shuts down the periodic heartbeat background scheduler gracefully. */
    @PreDestroy
    public void shutdownScheduler() {
        heartbeatScheduler.shutdownNow();
    }

    /**
     * Executes the asynchronous processing pipeline for an active receipt run.
     *
     * @param receiptId unique receipt identifier
     * @param runId active processing run identifier
     */
    public void executeRun(UUID receiptId, UUID runId) {
        // Step 1: Acquire execution lease on the active receipt run
        String leaseToken = UuidGenerator.nextUuid().toString();
        boolean claimed = leaseManager.tryClaimRun(receiptId, runId, leaseToken);
        if (!claimed) {
            log.info(
                    "Receipt run {} on receipt {} could not be claimed or is already executing",
                    runId,
                    receiptId);
            return;
        }

        ReceiptRun run = runRepo.findById(runId).orElse(null);
        if (run == null) {
            log.warn("Claimed receipt run {} not found for receipt {}", runId, receiptId);
            return;
        }

        // Step 2: Schedule periodic heartbeat to retain lease during lengthy OCR/LLM inference
        ScheduledFuture<?> heartbeatFuture =
                heartbeatScheduler.scheduleAtFixedRate(
                        () -> {
                            try {
                                boolean renewed = leaseManager.heartbeat(receiptId, leaseToken);
                                if (!renewed) {
                                    log.warn(
                                            "Heartbeat failed for receipt {} with lease token {}: lease expired or superseded",
                                            receiptId,
                                            leaseToken);
                                }
                            } catch (Exception e) {
                                log.warn(
                                        "Exception during periodic heartbeat for receipt {}: {}",
                                        receiptId,
                                        e.getMessage());
                            }
                        },
                        HEARTBEAT_INITIAL_DELAY_SECONDS,
                        HEARTBEAT_INTERVAL_SECONDS,
                        TimeUnit.SECONDS);

        try {
            // Step 3: Advance to OCR inference stage under lease fence
            boolean stageUpdated =
                    leaseManager.updateRunStage(receiptId, runId, leaseToken, ReceiptRunStage.OCR_INFERENCE);
            if (!stageUpdated) {
                throw new RunLeaseFencedException(
                        "Lost lease before stage OCR_INFERENCE for run " + runId + " on receipt " + receiptId);
            }
            leaseManager.heartbeat(receiptId, leaseToken);

            List<ReceiptAsset> assets = assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId);
            List<StoredReceiptFile> files =
                    assets.stream()
                            .map(a -> new StoredReceiptFile(a.getFileName(), a.getMimeType(), a.getObjectKey()))
                            .toList();

            // Step 4: Run OCR document understanding outside database transaction
            OcrProcessingResult ocrResult = ocr.process(files);
            OcrAuditMetadata audit = ocr.auditMetadata(files);
            List<ReceiptPage> pages = ensurePages(receiptId, assets, ocrResult);
            leaseManager.heartbeat(receiptId, leaseToken);

            // Step 5: Advance to structured text parsing stage under lease fence
            stageUpdated =
                    leaseManager.updateRunStage(receiptId, runId, leaseToken, ReceiptRunStage.STRUCTURING);
            if (!stageUpdated) {
                throw new RunLeaseFencedException(
                        "Lost lease before stage STRUCTURING for run " + runId + " on receipt " + receiptId);
            }

            ParsedReceiptResult parsed = null;
            boolean isSelfStructured =
                    (ocr != null && ocr.isSelfStructured())
                            || (ocrResult != null && ocrResult.isStructured());

            if (!isSelfStructured && parser != null && ocrResult != null && ocrResult.rawText() != null) {
                try {
                    parsed = parser.parse(ocrResult.rawText(), ocrResult.confidenceScore());
                } catch (Exception ex) {
                    log.warn(
                            "Text parser failed on receipt {}, continuing with raw OCR extraction: {}",
                            receiptId,
                            ex.getMessage());
                }
            }
            leaseManager.heartbeat(receiptId, leaseToken);

            // Step 6: Build extraction result
            ReceiptExtractionResult extraction =
                    buildExtractionResult(ocrResult, parsed, assets, pages, audit);

            // Step 7: Finalize run under lease fence
            orchestrationWorker.finalizeRun(receiptId, leaseToken, extraction);
        } catch (RunLeaseFencedException ex) {
            log.warn(
                    "Receipt run {} on receipt {} was fenced (lease expired or superseded): {}",
                    runId,
                    receiptId,
                    ex.getMessage());
        } catch (Exception ex) {
            log.error(
                    "Failed to execute receipt run {} on receipt {}: {}",
                    runId,
                    receiptId,
                    ex.getMessage(),
                    ex);
            orchestrationWorker.failRun(receiptId, leaseToken, runId, ex.getMessage());
        } finally {
            heartbeatFuture.cancel(true);
        }
    }

    private ReceiptExtractionResult buildExtractionResult(
            OcrProcessingResult ocrResult,
            ParsedReceiptResult parsed,
            List<ReceiptAsset> assets,
            List<ReceiptPage> pages,
            OcrAuditMetadata audit) {
        String merchant = null;
        LocalDate date = null;
        String currency = null;
        BigDecimal total = null;
        List<ExtractedItem> items = new ArrayList<>();
        String rawText = ocrResult != null ? ocrResult.rawText() : null;
        String structuredData = "{}";

        if (parsed != null) {
            merchant = parsed.merchantName();
            date = parsed.purchasedAt();
            if (parsed.currency() != null) {
                currency = parsed.currency();
            }
            total = parsed.total();
            if (parsed.parsedJson() != null) {
                structuredData = parsed.parsedJson();
            }
            if (parsed.items() != null) {
                int ord = 1;
                for (DraftItemResult item : parsed.items()) {
                    items.add(
                            new ExtractedItem(ord++, item.name(), item.qty(), item.unitPrice(), item.amount()));
                }
            }
        } else if (ocrResult != null) {
            merchant = ocrResult.merchantName();
            date = ocrResult.purchasedAt();
            if (ocrResult.currency() != null) {
                currency = ocrResult.currency();
            }
            total = ocrResult.total();
            if (ocrResult.parsedJson() != null) {
                structuredData = ocrResult.parsedJson();
            }
            if (ocrResult.items() != null) {
                int ord = 1;
                for (DraftItemResult item : ocrResult.items()) {
                    items.add(
                            new ExtractedItem(ord++, item.name(), item.qty(), item.unitPrice(), item.amount()));
                }
            }
        }

        Map<String, ReceiptAsset> assetsByObjectKey = new HashMap<>();
        for (ReceiptAsset asset : assets) {
            if (asset.getObjectKey() != null) {
                assetsByObjectKey.put(asset.getObjectKey(), asset);
            }
        }
        Map<String, ReceiptPage> pagesByAssetAndNumber = new HashMap<>();
        for (ReceiptPage page : pages) {
            pagesByAssetAndNumber.put(page.getAssetId() + ":" + page.getPageNumber(), page);
        }

        List<EvidenceItem> evidence = new ArrayList<>();
        if (ocrResult != null && ocrResult.evidence() != null) {
            for (EvidenceResult source : ocrResult.evidence()) {
                if (!hasUsableEvidence(source)) {
                    continue;
                }
                ReceiptAsset asset = assetsByObjectKey.get(source.sourceObjectKey());
                if (asset == null) {
                    continue;
                }
                ReceiptPage page = pagesByAssetAndNumber.get(asset.getId() + ":" + source.pageNumber());
                if (page == null) {
                    // Page identity is part of the grounding contract; do not persist an unanchored box.
                    continue;
                }
                evidence.add(
                        new EvidenceItem(
                                source.fieldPath(),
                                page.getId(),
                                source.ymin(),
                                source.xmin(),
                                source.ymax(),
                                source.xmax(),
                                source.extractedText(),
                                source.confidenceScore()));
            }
        }

        List<String> warnings = new ArrayList<>();
        if (ocrResult != null && ocrResult.warnings() != null) {
            warnings.addAll(
                    ocrResult.warnings().stream()
                            .filter(w -> w != null && w.message() != null)
                            .map(
                                    w ->
                                            w.code() == null || w.code().isBlank()
                                                    ? w.message()
                                                    : w.code() + ": " + w.message())
                            .toList());
        }
        if (parsed != null && parsed.warnings() != null) {
            warnings.addAll(
                    parsed.warnings().stream()
                            .filter(w -> w != null && w.message() != null)
                            .map(
                                    w ->
                                            w.code() == null || w.code().isBlank()
                                                    ? w.message()
                                                    : w.code() + ": " + w.message())
                            .toList());
        }

        String engineName =
                audit != null && audit.engine() != null && !audit.engine().isBlank()
                        ? audit.engine()
                        : "unknown";

        String schemaVersion =
                ocrResult != null
                                && ocrResult.schemaVersion() != null
                                && !ocrResult.schemaVersion().isBlank()
                        ? ocrResult.schemaVersion()
                        : "1.0";

        return new ReceiptExtractionResult(
                engineName,
                schemaVersion,
                merchant,
                date,
                currency,
                total,
                items,
                evidence,
                warnings,
                rawText,
                structuredData);
    }

    /** Rejects unbounded or incomplete source geometry before it can reach the non-null DB boxes. */
    private boolean hasUsableEvidence(EvidenceResult source) {
        return source != null
                && source.fieldPath() != null
                && !source.fieldPath().isBlank()
                && source.ymin() != null
                && source.xmin() != null
                && source.ymax() != null
                && source.xmax() != null
                && source.ymin() >= 0
                && source.xmin() >= 0
                && source.ymax() <= 1000
                && source.xmax() <= 1000
                && source.ymax() > source.ymin()
                && source.xmax() > source.xmin();
    }

    /** Creates missing page identities from OCR page numbers without inventing evidence geometry. */
    private List<ReceiptPage> ensurePages(
            UUID receiptId, List<ReceiptAsset> assets, OcrProcessingResult ocrResult) {
        List<ReceiptPage> existing = pageRepo.findByReceiptIdOrderByReceiptPageOrdinalAsc(receiptId);
        Map<String, ReceiptPage> pagesByAssetAndNumber = new HashMap<>();
        for (ReceiptPage page : existing) {
            if (page.getAssetId() != null && page.getPageNumber() != null) {
                pagesByAssetAndNumber.putIfAbsent(page.getAssetId() + ":" + page.getPageNumber(), page);
            }
        }
        Map<String, Integer> maxPageByObjectKey = new HashMap<>();
        for (ReceiptAsset asset : assets) {
            maxPageByObjectKey.put(asset.getObjectKey(), 1);
        }
        if (ocrResult != null && ocrResult.evidence() != null) {
            for (EvidenceResult evidence : ocrResult.evidence()) {
                if (evidence != null && evidence.sourceObjectKey() != null && evidence.pageNumber() > 0) {
                    maxPageByObjectKey.merge(evidence.sourceObjectKey(), evidence.pageNumber(), Math::max);
                }
            }
        }
        int nextOrdinal =
                existing.stream()
                                .map(ReceiptPage::getReceiptPageOrdinal)
                                .filter(java.util.Objects::nonNull)
                                .max(Integer::compareTo)
                                .orElse(0)
                        + 1;
        List<ReceiptPage> created = new ArrayList<>();
        for (ReceiptAsset asset : assets) {
            int pageCount = maxPageByObjectKey.getOrDefault(asset.getObjectKey(), 1);
            for (int pageNumber = 1; pageNumber <= pageCount; pageNumber++) {
                String key = asset.getId() + ":" + pageNumber;
                if (pagesByAssetAndNumber.containsKey(key)) {
                    continue;
                }
                ReceiptPage page = new ReceiptPage();
                page.setId(UuidGenerator.nextUuid());
                page.setAssetId(asset.getId());
                page.setReceiptId(receiptId);
                page.setPageNumber(pageNumber);
                page.setReceiptPageOrdinal(nextOrdinal++);
                page.setPreviewKey(asset.getObjectKey());
                page.setWidth(1000);
                page.setHeight(1000);
                page.setTransformRotation(0);
                page.setCreatedAt(java.time.OffsetDateTime.now());
                created.add(page);
                pagesByAssetAndNumber.put(key, page);
            }
        }
        if (!created.isEmpty()) {
            pageRepo.saveAll(created);
            existing = new ArrayList<>(existing);
            existing.addAll(created);
        }
        return existing;
    }
}
