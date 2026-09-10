package kakeibo.contexts.receipt.application;

import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptRunStage;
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
  private static final int HEARTBEAT_POOL_SIZE = 2;

  private final ReceiptRunRepository runRepo;
  private final ReceiptAssetRepository assetRepo;
  private final ReceiptRunLeaseManager leaseManager;
  private final ReceiptOrchestrationWorker orchestrationWorker;
  private final ReceiptOcrPort ocr;
  private final ReceiptTextParserPort parser;
  private final ScheduledExecutorService heartbeatScheduler;

  public ReceiptRunExecutionService(
      ReceiptRepository receiptRepo,
      ReceiptRunRepository runRepo,
      ReceiptAssetRepository assetRepo,
      ReceiptRunLeaseManager leaseManager,
      ReceiptOrchestrationWorker orchestrationWorker,
      ReceiptOcrPort ocr,
      ReceiptTextParserPort parser) {
    this.runRepo = runRepo;
    this.assetRepo = assetRepo;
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
    String leaseToken = UUID.randomUUID().toString();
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
      leaseManager.heartbeat(receiptId, leaseToken);

      // Step 5: Advance to structured text parsing stage under lease fence
      stageUpdated =
          leaseManager.updateRunStage(receiptId, runId, leaseToken, ReceiptRunStage.STRUCTURING);
      if (!stageUpdated) {
        throw new RunLeaseFencedException(
            "Lost lease before stage STRUCTURING for run " + runId + " on receipt " + receiptId);
      }

      ParsedReceiptResult parsed = null;
      if (parser != null && ocrResult != null && ocrResult.rawText() != null) {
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
      ReceiptExtractionResult extraction = buildExtractionResult(ocrResult, parsed);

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
      OcrProcessingResult ocrResult, ParsedReceiptResult parsed) {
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

    // Do not fabricate bounding boxes or confidence scores when coordinates are absent
    List<EvidenceItem> evidence = Collections.emptyList();

    return new ReceiptExtractionResult(
        "paddleocr",
        "1.0",
        merchant,
        date,
        currency,
        total,
        items,
        evidence,
        Collections.emptyList(),
        rawText,
        structuredData);
  }
}
