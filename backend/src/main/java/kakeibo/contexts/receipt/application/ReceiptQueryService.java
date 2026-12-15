package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_NOT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PREVIEW_ACCESS_DENIED;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptCursorCodec.Cursor;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenCodec;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenCodec.PreviewClaims;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftItem;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvidence;
import kakeibo.contexts.receipt.domain.ReceiptEvidenceRepository;
import kakeibo.contexts.receipt.domain.ReceiptPage;
import kakeibo.contexts.receipt.domain.ReceiptPageRepository;
import kakeibo.contexts.receipt.domain.ReceiptPosting;
import kakeibo.contexts.receipt.domain.ReceiptPostingRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owns read-only Receipt history, detail, draft, and preview application flows. */
@Service
@RequiredArgsConstructor
public class ReceiptQueryService {

    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;
    private static final int LIMIT_FETCH_OFFSET = 1;
    private static final int CURSOR_TAIL_OFFSET = 1;

    private final ReceiptRepository receiptRepository;
    private final ReceiptAssetRepository receiptAssetRepository;
    private final ReceiptDraftRepository receiptDraftRepository;
    private final ReceiptDraftItemRepository receiptDraftItemRepository;
    private final ReceiptEvidenceRepository receiptEvidenceRepository;
    private final ReceiptPageRepository receiptPageRepository;
    private final ReceiptRunRepository receiptRunRepository;
    private final ReceiptPostingRepository receiptPostingRepository;
    private final ReceiptObjectStoragePort objectStorage;
    private final ReceiptProcessingPolicy configuration;
    private final ReceiptPreviewTokenCodec previewTokens;
    private final ReceiptCursorCodec cursorCodec;
    private final ReceiptResultMapper resultMapper;

    /** Returns an ownership-filtered cursor page without waiting for asynchronous projections. */
    @Transactional(readOnly = true)
    public ListReceiptsResult listReceipts(ListReceiptsQuery query) {
        // Step 1: Normalize limit and decode cursor
        int limit =
                query.limit() == null ? DEFAULT_LIMIT : Math.min(Math.max(query.limit(), 1), MAX_LIMIT);
        Cursor cursor = cursorCodec.decode(query.cursor());

        // Step 2: Resolve optional state filter
        ReceiptState state = resolveState(query.status());

        // Step 3: Fetch page from persistent repository
        List<Receipt> rows =
                receiptRepository.findPage(
                        query.userId(),
                        state,
                        cursor != null ? cursor.createdAt() : null,
                        cursor != null ? cursor.id() : null,
                        limit + LIMIT_FETCH_OFFSET);

        // Step 4: Calculate next cursor if more records exist
        String nextCursor = null;
        if (rows.size() > limit) {
            Receipt tail = rows.get(limit - CURSOR_TAIL_OFFSET);
            nextCursor = cursorCodec.encode(tail.getCreatedAt(), tail.getId());
            rows = rows.subList(0, limit);
        }

        // Step 5: Map items with short-lived preview URLs and asset metadata
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<ReceiptListItemResult> items =
                rows.stream()
                        .map(
                                receipt -> {
                                    List<ReceiptAsset> assets =
                                            receiptAssetRepository.findByReceiptIdOrderByOrdinalAsc(receipt.getId());
                                    ReceiptAsset primaryAsset = assets.isEmpty() ? null : assets.get(0);
                                    PreviewResult preview =
                                            buildPreview(receipt.getId(), query.userId(), primaryAsset, now);
                                    UUID confirmedTxId = null;
                                    if (receipt.getState() == ReceiptState.POSTED) {
                                        confirmedTxId =
                                                receiptPostingRepository
                                                        .findByReceiptId(receipt.getId())
                                                        .map(ReceiptPosting::getTransactionId)
                                                        .orElse(null);
                                    }
                                    String fileName = primaryAsset != null ? primaryAsset.getFileName() : null;
                                    return resultMapper.toListItem(receipt, preview, fileName, confirmedTxId);
                                })
                        .toList();

        // Step 6: Query status counts across all categories for owner
        java.util.Map<String, Long> statusCounts = new java.util.HashMap<>();
        java.util.Map<ReceiptState, Long> domainCounts =
                receiptRepository.countByStateForOwner(query.userId());
        long totalCount = 0;
        for (java.util.Map.Entry<ReceiptState, Long> entry : domainCounts.entrySet()) {
            statusCounts.put(entry.getKey().name(), entry.getValue());
            if (entry.getKey() != ReceiptState.CANCELLED) {
                totalCount += entry.getValue();
            }
        }
        statusCounts.put("ALL", totalCount);

        return new ListReceiptsResult(items, nextCursor, statusCounts);
    }

    /** Loads an ownership-filtered receipt view from authoritative Receipt state. */
    @Transactional(readOnly = true)
    public ReceiptDetailResult getReceipt(GetReceiptQuery query) {
        // Step 1: Load owned root receipt
        Receipt receipt =
                receiptRepository
                        .findByIdAndOwnerId(query.receiptId(), query.userId())
                        .orElseThrow(() -> new NotFoundException("Receipt not found"));

        // Step 2: Load primary physical asset
        List<ReceiptAsset> assets =
                receiptAssetRepository.findByReceiptIdOrderByOrdinalAsc(receipt.getId());
        ReceiptAsset primaryAsset = assets.isEmpty() ? null : assets.get(0);

        // Step 3: Load latest execution run
        List<ReceiptRun> runs = receiptRunRepository.findByReceiptIdOrderByAttemptDesc(receipt.getId());
        ReceiptRun latestRun = runs.isEmpty() ? null : runs.get(0);

        // Step 4: Load draft if available
        ReceiptDraft draft = receiptDraftRepository.findByReceiptId(receipt.getId()).orElse(null);

        // Step 5: Load confirmed transaction ID if posted
        UUID confirmedTxId =
                receiptPostingRepository
                        .findByReceiptId(receipt.getId())
                        .map(ReceiptPosting::getTransactionId)
                        .orElse(null);

        // Step 6: Build preview and assemble result
        PreviewResult preview =
                buildPreview(
                        receipt.getId(), query.userId(), primaryAsset, OffsetDateTime.now(ZoneOffset.UTC));
        return resultMapper.toReceiptDetail(
                receipt, primaryAsset, draft, latestRun, confirmedTxId, preview);
    }

    /** Loads the current editable draft and optimistic version for an owned receipt. */
    @Transactional(readOnly = true)
    public ReceiptDraftResult getDraft(GetDraftQuery query) {
        // Step 1: Validate receipt exists and is in reviewable or posted state
        Receipt receipt =
                receiptRepository
                        .findByIdAndOwnerId(query.receiptId(), query.userId())
                        .orElseThrow(() -> new NotFoundException("Receipt not found"));
        if (receipt.getState() != ReceiptState.REVIEW_READY
                && receipt.getState() != ReceiptState.POSTED) {
            throw new ConflictException(ERROR_DRAFT_NOT_READY);
        }

        // Step 2: Load draft aggregate
        ReceiptDraft draft =
                receiptDraftRepository
                        .findByReceiptId(receipt.getId())
                        .orElseThrow(() -> new NotFoundException("Draft not found"));

        // Step 3: Load line items
        List<ReceiptDraftItem> items =
                receiptDraftItemRepository.findByDraftIdOrderByOrdinalAsc(draft.getId());

        // Step 4: Load grounded bounding box evidence
        List<ReceiptEvidence> evidenceList = receiptEvidenceRepository.findByReceiptId(receipt.getId());
        List<ReceiptPage> pages =
                receiptPageRepository == null
                        ? List.of()
                        : receiptPageRepository.findByReceiptIdOrderByReceiptPageOrdinalAsc(receipt.getId());

        // Step 5: Map draft result
        return resultMapper.toDraftResult(receipt, draft, items, evidenceList, pages);
    }

    /** Issues short-lived preview access for an owned stored receipt. */
    @Transactional(readOnly = true)
    public PreviewResult getPreview(GetPreviewQuery query) {
        // Step 1: Validate owned receipt
        Receipt receipt =
                receiptRepository
                        .findByIdAndOwnerId(query.receiptId(), query.userId())
                        .orElseThrow(() -> new NotFoundException("Receipt not found"));

        // Step 2: Load primary asset and build preview
        List<ReceiptAsset> assets =
                receiptAssetRepository.findByReceiptIdOrderByOrdinalAsc(receipt.getId());
        ReceiptAsset primaryAsset = assets.isEmpty() ? null : assets.get(0);
        PreviewResult preview =
                buildPreview(
                        receipt.getId(), query.userId(), primaryAsset, OffsetDateTime.now(ZoneOffset.UTC));
        if (preview == null) {
            throw new ConflictException(ERROR_PREVIEW_ACCESS_DENIED);
        }
        return preview;
    }

    /** Returns private receipt bytes after validating the scoped preview token. */
    @Transactional(readOnly = true)
    public PreviewContentResult loadPreviewContent(UUID receiptId, String previewToken) {
        // Step 1: Parse and validate preview claims
        PreviewClaims claims = previewTokens.parse(previewToken);
        if (!receiptId.equals(claims.receiptId())) {
            throw new IllegalArgumentException(ERROR_PREVIEW_ACCESS_DENIED);
        }

        // Step 2: Verify receipt ownership
        Receipt receipt =
                receiptRepository
                        .findByIdAndOwnerId(receiptId, claims.userId())
                        .orElseThrow(() -> new NotFoundException("Receipt not found"));

        // Step 3: Load primary asset and read from storage
        List<ReceiptAsset> assets =
                receiptAssetRepository.findByReceiptIdOrderByOrdinalAsc(receipt.getId());
        ReceiptAsset primaryAsset = assets.isEmpty() ? null : assets.get(0);
        if (primaryAsset == null
                || primaryAsset.getObjectKey() == null
                || !objectStorage.exists(primaryAsset.getObjectKey())) {
            throw new NotFoundException("Preview not found");
        }
        return new PreviewContentResult(
                objectStorage.read(primaryAsset.getObjectKey()),
                primaryAsset.getMimeType(),
                primaryAsset.getFileName());
    }

    private PreviewResult buildPreview(
            UUID receiptId, UUID ownerId, ReceiptAsset asset, OffsetDateTime now) {
        if (asset == null
                || asset.getObjectKey() == null
                || !isPreviewable(asset.getMimeType())
                || !objectStorage.exists(asset.getObjectKey())) {
            return null;
        }
        Duration ttl = Duration.ofMinutes(configuration.previewUrlTtlMinutes());
        OffsetDateTime expiresAt = now.plus(ttl);
        String token = previewTokens.generate(ownerId, receiptId, ttl);
        String url = "/receipts/" + receiptId + "/preview/content?token=" + token;
        return new PreviewResult(url, expiresAt, asset.getMimeType());
    }

    private ReceiptState resolveState(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if ("READY_FOR_REVIEW".equals(normalized)) {
            return ReceiptState.REVIEW_READY;
        }
        if ("CONFIRMED".equals(normalized)) {
            return ReceiptState.POSTED;
        }
        try {
            return ReceiptState.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private boolean isPreviewable(String contentType) {
        String normalized = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        return "image/jpeg".equals(normalized)
                || "image/png".equals(normalized)
                || "image/webp".equals(normalized)
                || "application/pdf".equals(normalized);
    }

    /** Defines ownership, optional state filtering and cursor pagination for receipt history. */
    public record ListReceiptsQuery(UUID userId, String status, String cursor, Integer limit) {}

    /** Contains one receipt page and an opaque cursor when more history is available. */
    public record ListReceiptsResult(
            List<ReceiptListItemResult> items,
            String nextCursor,
            java.util.Map<String, Long> statusCounts) {
        public ListReceiptsResult(List<ReceiptListItemResult> items, String nextCursor) {
            this(items, nextCursor, java.util.Map.of());
        }
    }

    /** Compact receipt history projection. */
    public record ReceiptListItemResult(
            UUID receiptId,
            OffsetDateTime uploadedAt,
            String receiptStatus,
            String merchantPreview,
            BigDecimal totalPreview,
            String currencyPreview,
            String previewUrl,
            OffsetDateTime previewUrlExpiresAt,
            boolean retryable,
            LocalDate transactionDate,
            String fileName,
            UUID confirmedTransactionId) {
        public ReceiptListItemResult(
                UUID receiptId,
                OffsetDateTime uploadedAt,
                String receiptStatus,
                String merchantPreview,
                BigDecimal totalPreview,
                String currencyPreview,
                String previewUrl,
                OffsetDateTime previewUrlExpiresAt,
                boolean retryable) {
            this(
                    receiptId,
                    uploadedAt,
                    receiptStatus,
                    merchantPreview,
                    totalPreview,
                    currencyPreview,
                    previewUrl,
                    previewUrlExpiresAt,
                    retryable,
                    null,
                    null,
                    null);
        }
    }

    /** Identifies a receipt detail query constrained by its owner. */
    public record GetReceiptQuery(UUID userId, UUID receiptId) {}

    /** Authoritative receipt detail assembled from session, draft and latest job state. */
    public record ReceiptDetailResult(
            UUID receiptId,
            String receiptStatus,
            String processingStage,
            OffsetDateTime uploadedAt,
            FileInfoResult file,
            PreviewResult preview,
            List<WarningResult> warnings,
            ErrorResult error,
            DraftSummaryResult draftSummary,
            ProcessingAuditResult audit,
            UUID confirmedTransactionId,
            boolean retryable,
            JobInfoResult latestJob) {}

    /** Immutable metadata describing the originally uploaded file. */
    public record FileInfoResult(String fileName, String contentType, long sizeBytes) {}

    /** Short-lived application link and media type for previewable receipt content. */
    public record PreviewResult(String url, OffsetDateTime expiresAt, String contentType) {}

    /** Client-visible warning that does not fail Receipt processing. */
    public record WarningResult(String code, String message) {}

    /** Client-visible failure information for a receipt or processing attempt. */
    public record ErrorResult(String code, String message) {}

    /** Compact draft information embedded in a receipt detail response. */
    public record DraftSummaryResult(
            UUID draftId,
            String merchantName,
            BigDecimal total,
            String currency,
            OffsetDateTime updatedAt) {}

    /** Latest processing-attempt state shown with a receipt. */
    public record JobInfoResult(
            UUID jobId,
            String jobStatus,
            String stage,
            int attemptNo,
            String errorCode,
            String errorMessage,
            ProcessingAuditResult audit,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt) {}

    /** Identifies the OCR and parser implementations that produced persisted Receipt data. */
    public record ProcessingAuditResult(
            String ocrProvider,
            String ocrEngine,
            String parserProvider,
            String parserModel,
            String parserPromptVersion) {}

    /** Identifies the current draft query through its owning receipt. */
    public record GetDraftQuery(UUID userId, UUID receiptId) {}

    /** Grounded bounding box coordinate evidence linking an extracted field to source page. */
    public record ReceiptEvidenceResult(
            UUID id,
            String fieldPath,
            UUID pageId,
            UUID assetId,
            Integer pageNumber,
            Integer receiptPageOrdinal,
            BoundingBoxResult boundingBox,
            String extractedText,
            BigDecimal confidenceScore) {

        /** Keeps source compatibility for callers that only have a page identifier. */
        public ReceiptEvidenceResult(
                UUID id,
                String fieldPath,
                UUID pageId,
                BoundingBoxResult boundingBox,
                String extractedText,
                BigDecimal confidenceScore) {
            this(id, fieldPath, pageId, null, null, null, boundingBox, extractedText, confidenceScore);
        }
    }

    /** Bounding box coordinates normalized across 0-1000 coordinate space. */
    public record BoundingBoxResult(Integer ymin, Integer xmin, Integer ymax, Integer xmax) {}

    /** Editable receipt fields plus the optimistic version required for the next mutation. */
    public record ReceiptDraftResult(
            UUID draftId,
            UUID receiptId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note,
            List<DraftItemResult> items,
            List<ReceiptEvidenceResult> evidence,
            List<WarningResult> warnings,
            BigDecimal confidenceScore,
            ProcessingAuditResult audit,
            long version,
            OffsetDateTime updatedAt,
            boolean editable) {}

    /** Normalized line item returned at the Receipt query boundary. */
    public record DraftItemResult(
            String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    /** Identifies an owned receipt for which preview access should be issued. */
    public record GetPreviewQuery(UUID userId, UUID receiptId) {}

    /** Returns the active OCR processing mode. */
    public String processingMode() {
        return configuration.processingMode();
    }

    /** Returns the active OCR profile. */
    public String profile() {
        return configuration.profile();
    }

    /** Private preview payload returned after scoped token validation. */
    public record PreviewContentResult(byte[] bytes, String contentType, String fileName) {}
}
