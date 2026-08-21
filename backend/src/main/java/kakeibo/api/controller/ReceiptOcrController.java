package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItem;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItemRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftSummary;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftWarning;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ErrorInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.FileInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.JobInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.PreviewInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ProcessingAuditInfo;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDetailResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDraftResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptListItem;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptListResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.RegisterUploadRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.RegisterUploadResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.RetryReceiptResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UpdateDraftRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadBinaryResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadInstruction;
import kakeibo.contexts.receipt.application.ReceiptCommandService;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ConfirmDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.DraftItemCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ReceiptConfirmResult;
import kakeibo.contexts.receipt.application.ReceiptCommandService.RegisterUploadCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.RegisterUploadResult;
import kakeibo.contexts.receipt.application.ReceiptCommandService.RetryReceiptCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.RetryReceiptResult;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UpdateDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UploadBinaryCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UploadBinaryResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetDraftQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetPreviewQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetReceiptQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ListReceiptsQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.PreviewContentResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDetailResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptListItemResult;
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

/** Exposes authenticated Receipt upload, review, confirmation, and preview HTTP endpoints. */
@RestController
@RequestMapping
public class ReceiptOcrController {

  private final ReceiptCommandService receiptCommands;
  private final ReceiptQueryService receiptQueries;

  /** Creates the HTTP adapter with separate Receipt command and query boundaries. */
  public ReceiptOcrController(
      ReceiptCommandService receiptCommands, ReceiptQueryService receiptQueries) {
    this.receiptCommands = receiptCommands;
    this.receiptQueries = receiptQueries;
  }

  /** Registers receipt metadata before the client sends its binary payload. */
  @PostMapping("/receipts/uploads/register")
  @MutationAction("receipt.register_upload")
  public ResponseEntity<RegisterUploadResponse> registerUpload(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody RegisterUploadRequest request) {
    return ResponseEntity.status(201)
        .body(
            toResponse(
                receiptCommands.registerUpload(
                    new RegisterUploadCommand(
                        principal.id(),
                        request.fileName(),
                        request.contentType(),
                        request.sizeBytes()))));
  }

  /** Accepts binary content for an owned registered receipt. */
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
            receiptCommands.uploadBinary(
                new UploadBinaryCommand(
                    principal.id(),
                    receiptId,
                    file.getOriginalFilename(),
                    file.getContentType(),
                    readBytes(file)))));
  }

  /** Schedules another processing attempt for an eligible failed receipt. */
  @PostMapping("/receipts/{receiptId}/retry")
  @MutationAction("receipt.retry")
  public ResponseEntity<RetryReceiptResponse> retryReceipt(
      @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
    return ResponseEntity.accepted()
        .body(
            toResponse(
                receiptCommands.retryReceipt(new RetryReceiptCommand(principal.id(), receiptId))));
  }

  /** Returns the authenticated user's cursor-paged receipt history. */
  @GetMapping("/receipts")
  public ResponseEntity<ReceiptListResponse> listReceipts(
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "cursor", required = false) String cursor,
      @RequestParam(name = "limit", required = false) Integer limit) {
    return ResponseEntity.ok(
        toResponse(
            receiptQueries.listReceipts(
                new ListReceiptsQuery(principal.id(), status, cursor, limit))));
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

  /** Applies optimistic user corrections to a reviewable draft. */
  @PatchMapping("/drafts/{draftId}")
  @MutationAction("receipt.update_draft")
  public ResponseEntity<ReceiptDraftResponse> updateDraft(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable("draftId") UUID draftId,
      @Valid @RequestBody UpdateDraftRequest request) {
    return ResponseEntity.ok(
        toResponse(
            receiptCommands.updateDraft(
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

  /** Confirms a reviewed draft idempotently into a Ledger transaction. */
  @PostMapping("/drafts/{draftId}/confirm")
  @MutationAction("receipt.confirm_draft")
  public ResponseEntity<ConfirmDraftResponse> confirmDraft(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable("draftId") UUID draftId,
      @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody ConfirmDraftRequest request) {
    return ResponseEntity.ok(
        toResponse(
            receiptCommands.confirmDraft(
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
        result.items().stream().map(this::toResponse).toList(), result.nextCursor());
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
        result.retryable());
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
    return new ReceiptDraftResponse(
        result.draftId(),
        result.receiptId(),
        result.merchantName(),
        result.purchasedAt(),
        result.currency(),
        result.subtotal(),
        result.tax(),
        result.total(),
        result.categoryId(),
        result.items().stream()
            .map(item -> new DraftItem(item.name(), item.qty(), item.unitPrice(), item.amount()))
            .toList(),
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
