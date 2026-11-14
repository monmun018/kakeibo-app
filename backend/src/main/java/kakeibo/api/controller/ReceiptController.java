package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.BoundingBoxDto;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.CancelReceiptResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.CompleteAssetUploadResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmReceiptRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmReceiptResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItem;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItemRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftSummary;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftWarning;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ErrorInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.FileInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.JobInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.PatchDraftRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.PreviewInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ProcessingAuditInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptCapabilitiesResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDetailResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDraftResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptEvidenceDto;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptListItem;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptListResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.RegisterUploadRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.RegisterUploadResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.RetryReceiptResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UpdateDraftRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadAssetBinaryResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadBinaryResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadInstruction;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadIntentItemResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadManifestRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadManifestResponse;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.DraftItemCommand;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.DraftItemPatch;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.UpdateDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.UpdateDraftPatchCommand;
import kakeibo.contexts.receipt.application.ReceiptPostingCommandService;
import kakeibo.contexts.receipt.application.ReceiptPostingCommandService.ConfirmDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptPostingCommandService.ReceiptConfirmResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetDraftQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetPreviewQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetReceiptQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ListReceiptsQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.PreviewContentResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDetailResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptListItemResult;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RegisterUploadCommand;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RegisterUploadResult;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RetryReceiptCommand;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RetryReceiptResult;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.UploadBinaryCommand;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.UploadBinaryResult;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.ReceiptUploadManifest;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

/**
 * Unified REST controller for the redesigned Receipt OCR workflow, multi-asset manifest uploads,
 * debounced draft patches, atomic ledger confirmation postings, and backward-compatible endpoints.
 */
@RestController
@RequestMapping
public class ReceiptController {

    private static final int MAX_PAGES_PER_RECEIPT = 10;
    private static final int MAX_RECEIPTS_PER_BATCH = 20;
    private static final int HTTP_STATUS_CREATED = 201;
    private static final int DEFAULT_DRAFT_VERSION = 1;

    private static final List<String> SUPPORTED_MIME_TYPES =
            List.of(
                    MediaType.IMAGE_JPEG_VALUE,
                    MediaType.IMAGE_PNG_VALUE,
                    "image/webp",
                    "image/heic",
                    MediaType.APPLICATION_PDF_VALUE);

    private final ReceiptUploadCommandService uploadCommands;
    private final ReceiptDraftCommandService draftCommands;
    private final ReceiptPostingCommandService postingCommands;
    private final ReceiptQueryService receiptQueries;
    private final ReceiptUploadIntentService uploadIntentService;
    private final ObjectMapper objectMapper;

    /** Initializes the controller with upload, draft, posting, query, and manifest dependencies. */
    public ReceiptController(
            ReceiptUploadCommandService uploadCommands,
            ReceiptDraftCommandService draftCommands,
            ReceiptPostingCommandService postingCommands,
            ReceiptQueryService receiptQueries,
            ReceiptUploadIntentService uploadIntentService,
            ObjectMapper objectMapper) {
        this.uploadCommands = uploadCommands;
        this.draftCommands = draftCommands;
        this.postingCommands = postingCommands;
        this.receiptQueries = receiptQueries;
        this.uploadIntentService = uploadIntentService;
        this.objectMapper = objectMapper;
    }

    /** Returns runtime upload capabilities, supported MIME types, and batch constraints. */
    @GetMapping("/receipts/capabilities")
    public ResponseEntity<ReceiptCapabilitiesResponse> getCapabilities() {
        return ResponseEntity.ok(
                new ReceiptCapabilitiesResponse(
                        ReceiptUploadIntentService.MAX_FILE_SIZE_BYTES,
                        MAX_PAGES_PER_RECEIPT,
                        MAX_RECEIPTS_PER_BATCH,
                        SUPPORTED_MIME_TYPES,
                        receiptQueries.processingMode(),
                        receiptQueries.profile()));
    }

    /** Declares a multi-asset upload manifest and allocates presigned staging upload URLs. */
    @PostMapping("/receipts/upload-manifest")
    @MutationAction("receipt.upload_manifest")
    public ResponseEntity<UploadManifestResponse> createUploadManifest(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(name = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody UploadManifestRequest request) {
        // Step 1: Map incoming asset declarations
        List<ReceiptUploadIntentService.AssetDeclaration> assets =
                request.assets().stream()
                        .map(
                                a ->
                                        new ReceiptUploadIntentService.AssetDeclaration(
                                                a.fileName(), a.contentType(), a.sizeBytes()))
                        .toList();

        // Step 2: Register manifest and allocate presigned intent items
        ReceiptUploadManifest manifest =
                uploadIntentService.registerReceiptUploadManifest(principal.id().toString(), assets);

        // Step 3: Map allocated intents to response items
        List<UploadIntentItemResponse> items =
                manifest.intents().stream()
                        .map(
                                i ->
                                        new UploadIntentItemResponse(
                                                i.intentId(), i.ordinal(), i.uploadUrl(), Map.of(), i.expiresAt()))
                        .toList();

        return ResponseEntity.status(HTTP_STATUS_CREATED)
                .body(new UploadManifestResponse(manifest.receiptId(), null, items));
    }

    /**
     * Marks an individual asset upload intent complete and triggers processing once all assets
     * arrive.
     */
    @PostMapping("/receipts/{receiptId}/assets/{intentId}/complete")
    @MutationAction("receipt.complete_asset_upload")
    public ResponseEntity<CompleteAssetUploadResponse> completeAssetUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @PathVariable("intentId") UUID intentId) {
        uploadIntentService.completeAssetUpload(principal.id().toString(), receiptId, intentId);
        return ResponseEntity.ok(new CompleteAssetUploadResponse(receiptId, intentId, "COMPLETED"));
    }

    /**
     * Accepts raw binary content for a staged upload intent asset, storing it directly into staging
     * object storage.
     */
    @PostMapping(
            value = "/receipts/{receiptId}/assets/{intentId}/binary",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @MutationAction("receipt.upload_asset_binary")
    public ResponseEntity<UploadAssetBinaryResponse> uploadAssetBinary(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @PathVariable("intentId") UUID intentId,
            @RequestPart("file") MultipartFile file) {
        // Step 1: Read and validate binary payload
        byte[] bytes = readBytes(file);

        // Step 2: Store binary payload into staging object storage under owner verification
        uploadIntentService.storeStagingAsset(principal.id().toString(), receiptId, intentId, bytes);

        return ResponseEntity.ok(new UploadAssetBinaryResponse(receiptId, intentId, "UPLOADED"));
    }

    /** Applies debounced optimistic corrections to an in-review receipt draft. */
    @PatchMapping("/receipts/{receiptId}/draft")
    @MutationAction("receipt.patch_draft")
    public ResponseEntity<ReceiptDraft> patchDraft(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @RequestHeader(name = "X-Expected-Version", required = false) Integer expectedVersionHeader,
            @RequestHeader(name = "X-Idempotency-Key", required = false) String xIdempotencyKey,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody String rawPayload) {
        long expectedVersion =
                expectedVersionHeader != null ? expectedVersionHeader.longValue() : DEFAULT_DRAFT_VERSION;
        String key = xIdempotencyKey != null ? xIdempotencyKey : idempotencyKey;
        if (key == null || key.isBlank()) {
            key = UuidGenerator.nextUuid().toString();
        }

        PatchDraftRequest request;
        Set<String> providedFields;
        try {
            request = objectMapper.readValue(rawPayload, PatchDraftRequest.class);
            @SuppressWarnings("unchecked")
            Map<String, Object> rawMap = objectMapper.readValue(rawPayload, Map.class);
            providedFields = rawMap != null ? rawMap.keySet() : Set.of();
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Invalid JSON payload for draft patch: " + e.getMessage(), e);
        }

        List<DraftItemPatch> items = null;
        if (request.items() != null) {
            items =
                    request.items().stream()
                            .map(
                                    item ->
                                            new DraftItemPatch(
                                                    item.ordinal(),
                                                    item.label(),
                                                    item.quantity(),
                                                    item.unitPrice(),
                                                    item.amount()))
                            .toList();
        }

        UpdateDraftPatchCommand command =
                new UpdateDraftPatchCommand(
                        providedFields,
                        request.merchantName(),
                        request.transactionDate(),
                        request.currency(),
                        request.totalAmount(),
                        request.accountId(),
                        request.categoryId(),
                        request.note(),
                        items);

        ReceiptDraft draft =
                draftCommands.patchDraft(receiptId, principal.id(), expectedVersion, command, key);
        return ResponseEntity.ok(draft);
    }

    /** Confirms a reviewed receipt draft into a canonical ledger transaction idempotently. */
    @PostMapping("/receipts/{receiptId}/confirm")
    @MutationAction("receipt.confirm")
    public ResponseEntity<ConfirmReceiptResponse> confirmReceipt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @RequestHeader(name = "X-Expected-Version") Long expectedVersion,
            @RequestHeader(name = "X-Idempotency-Key", required = false) String xIdempotencyKey,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ConfirmReceiptRequest request) {
        if (expectedVersion == null) {
            throw new IllegalArgumentException("X-Expected-Version header is required");
        }
        String key =
                (xIdempotencyKey != null && !xIdempotencyKey.isBlank()) ? xIdempotencyKey : idempotencyKey;
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException(
                    "Idempotency key header (X-Idempotency-Key or Idempotency-Key) is required");
        }

        ReceiptConfirmCommand command =
                new ReceiptConfirmCommand(
                        request.merchantName(),
                        request.transactionDate(),
                        request.currency(),
                        request.totalAmount(),
                        request.accountId(),
                        request.categoryId(),
                        request.note());

        UUID transactionId =
                postingCommands.confirmReceipt(receiptId, principal.id(), expectedVersion, command, key);
        return ResponseEntity.ok(new ConfirmReceiptResponse(transactionId));
    }

    /** Cancels an unconfirmed receipt aggregate. */
    @PostMapping("/receipts/{receiptId}/cancel")
    @MutationAction("receipt.cancel")
    public ResponseEntity<CancelReceiptResponse> cancelReceipt(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        Receipt cancelled = uploadCommands.cancelReceipt(receiptId, principal.id());
        return ResponseEntity.ok(
                new CancelReceiptResponse(cancelled.getId(), cancelled.getState().name()));
    }

    /**
     * Registers receipt metadata before the client sends its binary payload (legacy compatibility).
     */
    @PostMapping("/receipts/uploads/register")
    @MutationAction("receipt.register_upload")
    public ResponseEntity<RegisterUploadResponse> registerUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RegisterUploadRequest request) {
        return ResponseEntity.status(HTTP_STATUS_CREATED)
                .body(
                        toResponse(
                                uploadCommands.registerUpload(
                                        new RegisterUploadCommand(
                                                principal.id(),
                                                request.fileName(),
                                                request.contentType(),
                                                request.sizeBytes()))));
    }

    /** Accepts binary content for an owned registered receipt (legacy compatibility). */
    @PostMapping(
            value = "/receipts/{receiptId}/binary",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @MutationAction("receipt.upload_binary")
    public ResponseEntity<UploadBinaryResponse> uploadBinary(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(
                toResponse(
                        uploadCommands.uploadBinary(
                                new UploadBinaryCommand(
                                        principal.id(),
                                        receiptId,
                                        file.getOriginalFilename(),
                                        file.getContentType(),
                                        readBytes(file)))));
    }

    /** Schedules another processing attempt for an eligible failed receipt (legacy compatibility). */
    @PostMapping("/receipts/{receiptId}/retry")
    @MutationAction("receipt.retry")
    public ResponseEntity<RetryReceiptResponse> retryReceipt(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.accepted()
                .body(
                        toResponse(
                                uploadCommands.retryReceipt(new RetryReceiptCommand(principal.id(), receiptId))));
    }

    /** Returns the authenticated user's cursor-paged receipt history. */
    @GetMapping("/receipts")
    public ResponseEntity<ReceiptListResponse> listReceipts(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "filter", required = false) String filter,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", required = false) Integer limit) {
        String resolvedStatus = status != null ? status : filter;
        return ResponseEntity.ok(
                toResponse(
                        receiptQueries.listReceipts(
                                new ListReceiptsQuery(principal.id(), resolvedStatus, cursor, limit))));
    }

    /** Returns authoritative detail for an owned receipt. */
    @GetMapping("/receipts/{receiptId}")
    public ResponseEntity<ReceiptDetailResponse> getReceipt(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(
                toResponse(receiptQueries.getReceipt(new GetReceiptQuery(principal.id(), receiptId))));
    }

    /** Returns the current review draft for an owned receipt. */
    @GetMapping("/receipts/{receiptId}/draft")
    public ResponseEntity<ReceiptDraftResponse> getDraft(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(
                toResponse(receiptQueries.getDraft(new GetDraftQuery(principal.id(), receiptId))));
    }

    /** Issues short-lived preview access for an owned receipt. */
    @GetMapping("/receipts/{receiptId}/preview")
    public ResponseEntity<PreviewInfo> getPreview(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(
                toResponse(receiptQueries.getPreview(new GetPreviewQuery(principal.id(), receiptId))));
    }

    /** Streams private receipt content after scoped preview-token validation. */
    @GetMapping("/receipts/{receiptId}/preview/content")
    public ResponseEntity<ByteArrayResource> getPreviewContent(
            @PathVariable("receiptId") UUID receiptId, @RequestParam("token") String token) {
        PreviewContentResult result = receiptQueries.loadPreviewContent(receiptId, token);
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        try {
            mediaType = MediaType.parseMediaType(result.contentType());
        } catch (Exception ignored) {
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(result.fileName()).build().toString())
                .body(new ByteArrayResource(result.bytes()));
    }

    /** Applies optimistic user corrections to a reviewable draft (legacy compatibility). */
    @PatchMapping("/drafts/{draftId}")
    @MutationAction("receipt.update_draft")
    public ResponseEntity<ReceiptDraftResponse> updateDraft(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("draftId") UUID draftId,
            @Valid @RequestBody UpdateDraftRequest request) {
        return ResponseEntity.ok(
                toResponse(
                        draftCommands.updateDraft(
                                new UpdateDraftCommand(
                                        principal.id(),
                                        draftId,
                                        request.expectedVersion(),
                                        request.merchantName(),
                                        request.purchasedAt(),
                                        request.currency(),
                                        request.subtotal(),
                                        request.tax(),
                                        request.total(),
                                        request.categoryId(),
                                        request.items() != null
                                                ? request.items().stream().map(this::toCommand).toList()
                                                : null))));
    }

    /** Confirms a reviewed draft idempotently into a Ledger transaction (legacy compatibility). */
    @PostMapping("/drafts/{draftId}/confirm")
    @MutationAction("receipt.confirm_draft")
    public ResponseEntity<ConfirmDraftResponse> confirmDraft(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("draftId") UUID draftId,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ConfirmDraftRequest request) {
        return ResponseEntity.ok(
                toResponse(
                        postingCommands.confirmDraft(
                                new ConfirmDraftCommand(
                                        principal.id(),
                                        draftId,
                                        idempotencyKey,
                                        request.expectedDraftVersion(),
                                        request.accountId(),
                                        request.categoryId(),
                                        request.noteTemplate(),
                                        request.txnDateOverride()))));
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private DraftItemCommand toCommand(DraftItemRequest request) {
        return new DraftItemCommand(
                request.name(), request.qty(), request.unitPrice(), request.amount());
    }

    private RegisterUploadResponse toResponse(RegisterUploadResult result) {
        return new RegisterUploadResponse(
                result.receiptId(),
                result.receiptStatus(),
                new UploadInstruction(
                        result.upload().method(), result.upload().url(), result.upload().contentType()),
                result.expiresAt());
    }

    private UploadBinaryResponse toResponse(UploadBinaryResult result) {
        return new UploadBinaryResponse(
                result.receiptId(), result.receiptStatus(), result.processingStage(), result.uploadedAt());
    }

    private RetryReceiptResponse toResponse(RetryReceiptResult result) {
        return new RetryReceiptResponse(
                result.receiptId(),
                result.receiptStatus(),
                result.processingStage(),
                result.jobId(),
                result.attemptNo());
    }

    private ReceiptListResponse toResponse(ReceiptQueryService.ListReceiptsResult result) {
        return new ReceiptListResponse(
                result.items().stream().map(this::toResponse).toList(),
                result.nextCursor(),
                result.statusCounts());
    }

    private ReceiptListItem toResponse(ReceiptListItemResult result) {
        return new ReceiptListItem(
                result.receiptId(),
                result.uploadedAt(),
                result.receiptStatus(),
                result.merchantPreview(),
                result.totalPreview(),
                result.currencyPreview(),
                result.previewUrl(),
                result.previewUrlExpiresAt(),
                result.retryable(),
                result.transactionDate(),
                result.fileName(),
                result.confirmedTransactionId());
    }

    private ReceiptDetailResponse toResponse(ReceiptDetailResult result) {
        return new ReceiptDetailResponse(
                result.receiptId(),
                result.receiptStatus(),
                result.processingStage(),
                result.uploadedAt(),
                new FileInfo(
                        result.file().fileName(), result.file().contentType(), result.file().sizeBytes()),
                result.preview() != null ? toResponse(result.preview()) : null,
                result.warnings().stream().map(this::toResponse).toList(),
                result.error() != null
                        ? new ErrorInfo(result.error().code(), result.error().message())
                        : null,
                result.draftSummary() != null
                        ? new DraftSummary(
                                result.draftSummary().draftId(),
                                result.draftSummary().merchantName(),
                                result.draftSummary().total(),
                                result.draftSummary().currency(),
                                result.draftSummary().updatedAt())
                        : null,
                result.audit() != null ? toResponse(result.audit()) : null,
                result.confirmedTransactionId(),
                result.retryable(),
                result.latestJob() != null
                        ? new JobInfo(
                                result.latestJob().jobId(),
                                result.latestJob().jobStatus(),
                                result.latestJob().stage(),
                                result.latestJob().attemptNo(),
                                result.latestJob().errorCode(),
                                result.latestJob().errorMessage(),
                                result.latestJob().audit() != null ? toResponse(result.latestJob().audit()) : null,
                                result.latestJob().startedAt(),
                                result.latestJob().finishedAt())
                        : null);
    }

    private PreviewInfo toResponse(ReceiptQueryService.PreviewResult result) {
        return new PreviewInfo(result.url(), result.expiresAt(), result.contentType());
    }

    private DraftWarning toResponse(ReceiptQueryService.WarningResult result) {
        return new DraftWarning(result.code(), result.message());
    }

    private ProcessingAuditInfo toResponse(ReceiptQueryService.ProcessingAuditResult result) {
        return new ProcessingAuditInfo(
                result.ocrProvider(),
                result.ocrEngine(),
                result.parserProvider(),
                result.parserModel(),
                result.parserPromptVersion());
    }

    private ReceiptDraftResponse toResponse(ReceiptDraftResult result) {
        List<ReceiptEvidenceDto> evidence =
                result.evidence() != null
                        ? result.evidence().stream()
                                .map(
                                        e ->
                                                new ReceiptEvidenceDto(
                                                        e.id(),
                                                        e.fieldPath(),
                                                        e.pageId(),
                                                        e.assetId(),
                                                        e.pageNumber(),
                                                        e.receiptPageOrdinal(),
                                                        e.boundingBox() != null
                                                                ? new BoundingBoxDto(
                                                                        e.boundingBox().ymin(),
                                                                        e.boundingBox().xmin(),
                                                                        e.boundingBox().ymax(),
                                                                        e.boundingBox().xmax())
                                                                : null,
                                                        e.extractedText(),
                                                        e.confidenceScore()))
                                .toList()
                        : List.of();
        return new ReceiptDraftResponse(
                result.draftId(),
                result.receiptId(),
                result.merchantName(),
                result.purchasedAt(),
                result.currency(),
                result.subtotal(),
                result.tax(),
                result.total(),
                result.totalAmount(),
                result.accountId(),
                result.categoryId(),
                result.note(),
                result.items().stream()
                        .map(item -> new DraftItem(item.name(), item.qty(), item.unitPrice(), item.amount()))
                        .toList(),
                evidence,
                result.warnings().stream().map(this::toResponse).toList(),
                result.confidenceScore(),
                result.audit() != null ? toResponse(result.audit()) : null,
                result.version(),
                result.updatedAt(),
                result.editable());
    }

    private ConfirmDraftResponse toResponse(ReceiptConfirmResult result) {
        return new ConfirmDraftResponse(
                result.transactionId(), result.draftId(), result.receiptId(), result.receiptStatus());
    }
}
