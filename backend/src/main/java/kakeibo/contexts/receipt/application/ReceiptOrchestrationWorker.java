package kakeibo.contexts.receipt.application;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftItem;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptEvidence;
import kakeibo.contexts.receipt.domain.ReceiptEvidenceRepository;
import kakeibo.contexts.receipt.domain.ReceiptExtraction;
import kakeibo.contexts.receipt.domain.ReceiptExtractionRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.platform.id.UuidGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Worker orchestrator responsible for executing receipt extraction pipelines and atomically
 * finalizing runs with fencing verification against expired leases or superseded attempts.
 */
@Slf4j
@Service
public class ReceiptOrchestrationWorker {

    private final JdbcTemplate jdbcTemplate;
    private final ReceiptRepository receiptRepo;
    private final ReceiptRunRepository runRepo;
    private final ReceiptExtractionRepository extractionRepo;
    private final ReceiptEvidenceRepository evidenceRepo;
    private final ReceiptDraftRepository draftRepo;
    private final ReceiptDraftItemRepository draftItemRepo;
    private final ReceiptEventRepository eventRepo;
    private final ReceiptUserEventCursorService cursorService;
    private final ReceiptJsonCodec jsonCodec;

    public ReceiptOrchestrationWorker(
            JdbcTemplate jdbcTemplate,
            ReceiptRepository receiptRepo,
            ReceiptRunRepository runRepo,
            ReceiptExtractionRepository extractionRepo,
            ReceiptEvidenceRepository evidenceRepo,
            ReceiptDraftRepository draftRepo,
            ReceiptDraftItemRepository draftItemRepo,
            ReceiptEventRepository eventRepo,
            ReceiptUserEventCursorService cursorService,
            ReceiptJsonCodec jsonCodec) {
        this.jdbcTemplate = jdbcTemplate;
        this.receiptRepo = receiptRepo;
        this.runRepo = runRepo;
        this.extractionRepo = extractionRepo;
        this.evidenceRepo = evidenceRepo;
        this.draftRepo = draftRepo;
        this.draftItemRepo = draftItemRepo;
        this.eventRepo = eventRepo;
        this.cursorService = cursorService;
        this.jsonCodec = jsonCodec;
    }

    /**
     * Thrown when an asynchronous worker attempts to commit a run whose lease has expired or whose
     * execution attempt has been superseded by a newer run.
     */
    public static class RunLeaseFencedException extends RuntimeException {
        public RunLeaseFencedException(String message) {
            super(message);
        }
    }

    /** Bounding box coordinates normalized to 0..1000 integer range. */
    public record BoundingBox(int ymin, int xmin, int ymax, int xmax) {}

    /** Grounded bounding box evidence linking an extracted field to its source page coordinates. */
    public record EvidenceItem(
            String fieldPath,
            UUID pageId,
            int ymin,
            int xmin,
            int ymax,
            int xmax,
            String extractedText,
            BigDecimal confidenceScore) {}

    /** Extracted tabular line item. */
    public record ExtractedItem(
            int ordinal, String label, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) {}

    /** Structured output payload delivered by the document understanding OCR/VLM service. */
    public record ReceiptExtractionResult(
            String engineName,
            String schemaVersion,
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount,
            List<ExtractedItem> items,
            List<EvidenceItem> evidence,
            List<String> warnings,
            String rawText,
            String structuredDataJson) {}

    /**
     * Generic Object overload for finalizeRun to accommodate various extraction payload envelopes.
     *
     * @param receiptId unique receipt identifier
     * @param leaseToken worker lease token
     * @param extractionPayload payload object containing extraction results
     */
    @Transactional
    public void finalizeRun(UUID receiptId, String leaseToken, Object extractionPayload) {
        if (extractionPayload instanceof ReceiptExtractionResult res) {
            finalizeRun(receiptId, leaseToken, res);
        } else {
            finalizeRun(receiptId, leaseToken, (ReceiptExtractionResult) null);
        }
    }

    /**
     * Atomically verifies lease fencing and commits extraction results, bounding box evidence, and
     * initial draft while transitioning the receipt to REVIEW_READY.
     *
     * @param receiptId unique receipt identifier
     * @param leaseToken worker lease token
     * @param extraction structured extraction results from document understanding engine
     * @throws RunLeaseFencedException if the lease expired or run was superseded
     */
    @Transactional
    public void finalizeRun(UUID receiptId, String leaseToken, ReceiptExtractionResult extraction) {
        // Step 1: Query and verify active run lease fence with row-level pessimistic write lock
        String fenceSql =
                """
                SELECT r.id AS receipt_id, r.owner_id, r.state AS receipt_state, r.active_run_id, r.version AS receipt_version,
                             run.id AS run_id, run.state AS run_state, run.lease_token, run.lease_expires_at
                FROM receipts r
                JOIN receipt_runs run ON r.active_run_id = run.id
                WHERE r.id = ?
                FOR UPDATE OF r, run
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(fenceSql, receiptId);
        if (rows.isEmpty()) {
            throw new RunLeaseFencedException(
                    "Lease expired or run superseded: receipt or active run not found for " + receiptId);
        }

        Map<String, Object> row = rows.get(0);
        String receiptState = (String) row.get("receipt_state");
        String runState = (String) row.get("run_state");
        String activeLeaseToken = (String) row.get("lease_token");
        Object expiresObj = row.get("lease_expires_at");
        OffsetDateTime leaseExpiresAt = null;
        if (expiresObj instanceof OffsetDateTime odt) {
            leaseExpiresAt = odt;
        } else if (expiresObj instanceof Timestamp ts) {
            leaseExpiresAt = ts.toInstant().atOffset(ZoneOffset.UTC);
        }

        OffsetDateTime now = OffsetDateTime.now();
        boolean isFenced =
                !"PROCESSING".equals(receiptState)
                        || !"RUNNING".equals(runState)
                        || activeLeaseToken == null
                        || !activeLeaseToken.equals(leaseToken)
                        || leaseExpiresAt == null
                        || !leaseExpiresAt.isAfter(now);

        if (isFenced) {
            throw new RunLeaseFencedException("Lease expired or run superseded for receipt " + receiptId);
        }

        UUID activeRunId = (UUID) row.get("active_run_id");
        UUID ownerId = (UUID) row.get("owner_id");
        long receiptVersion = ((Number) row.get("receipt_version")).longValue();

        // Step 2: Persist ReceiptExtraction
        UUID extractionId = UuidGenerator.nextUuid();
        ReceiptExtraction receiptExtraction = new ReceiptExtraction();
        receiptExtraction.setId(extractionId);
        receiptExtraction.setRunId(activeRunId);
        receiptExtraction.setReceiptId(receiptId);
        receiptExtraction.setEngineName(
                extraction != null && extraction.engineName() != null
                        ? extraction.engineName()
                        : "unknown");
        receiptExtraction.setSchemaVersion(
                extraction != null && extraction.schemaVersion() != null
                        ? extraction.schemaVersion()
                        : "1.0");
        receiptExtraction.setStructuredData(
                extraction != null && extraction.structuredDataJson() != null
                        ? extraction.structuredDataJson()
                        : "{}");
        receiptExtraction.setRawText(extraction != null ? extraction.rawText() : null);
        receiptExtraction.setCreatedAt(now);
        extractionRepo.save(receiptExtraction);

        // Step 3: Persist Grounded Bounding Box Evidence
        if (extraction != null && extraction.evidence() != null) {
            for (EvidenceItem ev : extraction.evidence()) {
                ReceiptEvidence evidence = new ReceiptEvidence();
                evidence.setId(UuidGenerator.nextUuid());
                evidence.setExtractionId(extractionId);
                evidence.setReceiptId(receiptId);
                evidence.setPageId(ev.pageId());
                evidence.setFieldPath(ev.fieldPath());
                evidence.setBoxYmin(ev.ymin());
                evidence.setBoxXmin(ev.xmin());
                evidence.setBoxYmax(ev.ymax());
                evidence.setBoxXmax(ev.xmax());
                evidence.setExtractedText(ev.extractedText());
                evidence.setConfidenceScore(ev.confidenceScore());
                evidence.setCreatedAt(now);
                evidenceRepo.save(evidence);
            }
        }

        // Step 4: Persist ReceiptDraft and Draft Items
        ReceiptDraft existingDraft = draftRepo.findByReceiptId(receiptId).orElse(null);
        UUID draftId;
        ReceiptDraft draft;
        if (existingDraft == null) {
            draftId = UuidGenerator.nextUuid();
            draft = new ReceiptDraft();
            draft.setId(draftId);
            draft.setReceiptId(receiptId);
            draft.setCreatedAt(now);
        } else {
            draftId = existingDraft.getId();
            draft = existingDraft;
            draftItemRepo.deleteByDraftId(draftId);
        }
        draft.setExtractionId(extractionId);
        draft.setMerchantName(extraction != null ? extraction.merchantName() : null);
        draft.setTransactionDate(extraction != null ? extraction.transactionDate() : null);
        draft.setCurrency(extraction != null ? extraction.currency() : null);
        draft.setTotalAmount(extraction != null ? extraction.totalAmount() : null);
        draft.setStatus("ACTIVE");
        draft.setValidationWarnings(
                extraction != null && extraction.warnings() != null
                        ? jsonCodec.write(
                                extraction.warnings().stream()
                                        .filter(java.util.Objects::nonNull)
                                        .map(ReceiptResultMapper::warningFromText)
                                        .toList())
                        : "[]");
        draft.setUpdatedAt(now);
        draftRepo.save(draft);

        if (extraction != null && extraction.items() != null) {
            for (ExtractedItem item : extraction.items()) {
                // Resolve amount: use Gemini's value, or compute qty × unitPrice as fallback.
                // Skip the item entirely if amount cannot be determined — the DB column is NOT NULL.
                BigDecimal resolvedAmount = item.amount();
                if (resolvedAmount == null && item.quantity() != null && item.unitPrice() != null) {
                    resolvedAmount = item.quantity().multiply(item.unitPrice());
                }
                if (resolvedAmount == null) {
                    log.warn(
                            "Skipping draft item '{}' (ordinal {}) — amount is null and cannot be computed"
                                    + " from qty={} × unitPrice={}",
                            item.label(),
                            item.ordinal(),
                            item.quantity(),
                            item.unitPrice());
                    continue;
                }

                ReceiptDraftItem draftItem = new ReceiptDraftItem();
                draftItem.setId(UuidGenerator.nextUuid());
                draftItem.setDraftId(draftId);
                draftItem.setOrdinal(item.ordinal());
                draftItem.setLabel(item.label());
                draftItem.setQuantity(item.quantity() != null ? item.quantity() : BigDecimal.ONE);
                draftItem.setUnitPrice(item.unitPrice());
                draftItem.setAmount(resolvedAmount);
                draftItem.setCreatedAt(now);
                draftItemRepo.save(draftItem);
            }
        }

        // Step 5: Mark ReceiptRun as completed
        ReceiptRun run = runRepo.findById(activeRunId).orElseThrow();
        run.setState(ReceiptRunState.SUCCEEDED);
        run.setStage(ReceiptRunStage.COMPLETED);
        run.setFinishedAt(now);
        run.setUpdatedAt(now);
        runRepo.save(run);

        // Step 6: Transition Receipt to REVIEW_READY
        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        receipt.setState(ReceiptState.REVIEW_READY);
        receipt.setCurrentDraftId(draftId);
        receipt.setMerchantSummary(draft.getMerchantName());
        receipt.setTotalSummary(draft.getTotalAmount());
        receipt.setCurrencySummary(draft.getCurrency());
        receipt.setTransactionDateSummary(draft.getTransactionDate());
        receipt.setUpdatedAt(now);
        receiptRepo.save(receipt);

        // Step 7: Record monotonic outbox event `receipt.review-ready`
        long sequence = cursorService.allocateNextSequence(ownerId);
        java.util.Map<String, Object> payloadMap = new java.util.LinkedHashMap<>();
        payloadMap.put("receiptId", receiptId.toString());
        payloadMap.put("state", "REVIEW_READY");
        payloadMap.put("draftId", draftId.toString());
        payloadMap.put("sequence", sequence);
        String payloadJson = jsonCodec.write(payloadMap);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        receiptVersion + 1,
                        "receipt.review-ready",
                        payloadJson);
        eventRepo.save(event);
    }

    /**
     * Atomically verifies lease fencing and transitions receipt and run to FAILED state. If the lease
     * expired or the run has been superseded or cancelled, the failure transition is fenced and
     * skipped so obsolete worker threads cannot corrupt newer state.
     *
     * @param receiptId unique receipt identifier
     * @param leaseToken worker lease token
     * @param runId processing run identifier that failed
     * @param errorMessage descriptive failure reason
     * @return {@code true} if the run and receipt were marked failed under valid lease; {@code false}
     *     if fenced
     */
    @Transactional
    public boolean failRun(UUID receiptId, String leaseToken, UUID runId, String errorMessage) {
        // Step 1: Query and verify active run lease fence with row-level pessimistic write lock
        String fenceSql =
                """
                SELECT r.id AS receipt_id, r.owner_id, r.state AS receipt_state, r.active_run_id, r.version AS receipt_version,
                             run.id AS run_id, run.state AS run_state, run.lease_token, run.lease_expires_at
                FROM receipts r
                JOIN receipt_runs run ON r.active_run_id = run.id
                WHERE r.id = ?
                FOR UPDATE OF r, run
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(fenceSql, receiptId);
        if (rows.isEmpty()) {
            log.warn("Cannot fail run {}: receipt or active run not found for {}", runId, receiptId);
            return false;
        }

        Map<String, Object> row = rows.get(0);
        UUID activeRunId = (UUID) row.get("active_run_id");
        String receiptState = (String) row.get("receipt_state");
        String runState = (String) row.get("run_state");
        String activeLeaseToken = (String) row.get("lease_token");
        Object expiresObj = row.get("lease_expires_at");
        OffsetDateTime leaseExpiresAt = null;
        if (expiresObj instanceof OffsetDateTime odt) {
            leaseExpiresAt = odt;
        } else if (expiresObj instanceof Timestamp ts) {
            leaseExpiresAt = ts.toInstant().atOffset(ZoneOffset.UTC);
        }

        OffsetDateTime now = OffsetDateTime.now();
        boolean isFenced =
                runId != null && !runId.equals(activeRunId)
                        || !"PROCESSING".equals(receiptState)
                        || !"RUNNING".equals(runState)
                        || activeLeaseToken == null
                        || !activeLeaseToken.equals(leaseToken)
                        || leaseExpiresAt == null
                        || !leaseExpiresAt.isAfter(now);

        if (isFenced) {
            log.warn(
                    "Fenced failure transition for run {} on receipt {}: lease expired or run superseded",
                    runId,
                    receiptId);
            return false;
        }

        // Step 2: Mark active run as FAILED
        ReceiptRun run = runRepo.findById(activeRunId).orElseThrow();
        run.setState(ReceiptRunState.FAILED);
        run.setStage(ReceiptRunStage.FAILED);
        run.setErrorMessage(errorMessage);
        run.setFinishedAt(now);
        run.setUpdatedAt(now);
        runRepo.save(run);

        // Step 3: Mark receipt as FAILED
        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        receipt.setState(ReceiptState.FAILED);
        receipt.setUpdatedAt(now);
        receiptRepo.save(receipt);

        // Step 4: Record monotonic outbox event receipt.failed
        UUID ownerId = (UUID) row.get("owner_id");
        long receiptVersion = ((Number) row.get("receipt_version")).longValue();
        long sequence = cursorService.allocateNextSequence(ownerId);
        java.util.Map<String, Object> payloadMap = new java.util.LinkedHashMap<>();
        payloadMap.put("receiptId", receiptId.toString());
        payloadMap.put("state", "FAILED");
        payloadMap.put("runId", runId != null ? runId.toString() : null);
        payloadMap.put("error", errorMessage != null ? errorMessage : "");
        payloadMap.put("sequence", sequence);
        String payloadJson = jsonCodec.write(payloadMap);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        receiptVersion + 1,
                        "receipt.failed",
                        payloadJson);
        eventRepo.save(event);

        return true;
    }
}
