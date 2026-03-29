package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItem;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItemRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftSummary;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftWarning;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ErrorInfo;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.FileInfo;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.JobInfo;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.PreviewInfo;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ProcessingAuditInfo;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDetailResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDraftResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptListItem;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptListResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.RegisterUploadRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.RegisterUploadResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.RetryReceiptResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.UpdateDraftRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadBinaryResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadInstruction;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.DraftItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.GetDraftQuery;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.GetPreviewQuery;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.GetReceiptQuery;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ListReceiptsQuery;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.PreviewContentResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptConfirmResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptDetailResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptListItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RegisterUploadCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RegisterUploadResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RetryReceiptCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RetryReceiptResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UpdateDraftCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UploadBinaryCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UploadBinaryResult;
import com.example.kakeibo.platform.observability.MutationAction;
import com.example.kakeibo.platform.security.UserPrincipal;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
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

@RestController
@RequestMapping
public class ReceiptOcrController {

    private final ReceiptOcrApplicationService receiptOcrApplicationService;

    public ReceiptOcrController(ReceiptOcrApplicationService receiptOcrApplicationService) {
        this.receiptOcrApplicationService = receiptOcrApplicationService;
    }

    @PostMapping("/receipts/uploads/register")
    @MutationAction("receipt.register_upload")
    public ResponseEntity<RegisterUploadResponse> registerUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RegisterUploadRequest request) {
        return ResponseEntity.status(201).body(toResponse(receiptOcrApplicationService.registerUpload(
                new RegisterUploadCommand(principal.id(), request.fileName(), request.contentType(), request.sizeBytes()))));
    }

    @PostMapping("/receipts/{receiptId}/binary")
    @MutationAction("receipt.upload_binary")
    public ResponseEntity<UploadBinaryResponse> uploadBinary(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.uploadBinary(new UploadBinaryCommand(
                principal.id(),
                receiptId,
                file.getOriginalFilename(),
                file.getContentType(),
                readBytes(file)))));
    }

    @PostMapping("/receipts/{receiptId}/retry")
    @MutationAction("receipt.retry")
    public ResponseEntity<RetryReceiptResponse> retryReceipt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.accepted().body(toResponse(receiptOcrApplicationService.retryReceipt(new RetryReceiptCommand(principal.id(), receiptId))));
    }

    @GetMapping("/receipts")
    public ResponseEntity<ReceiptListResponse> listReceipts(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", required = false) Integer limit) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.listReceipts(new ListReceiptsQuery(principal.id(), status, cursor, limit))));
    }

    @GetMapping("/receipts/{receiptId}")
    public ResponseEntity<ReceiptDetailResponse> getReceipt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.getReceipt(new GetReceiptQuery(principal.id(), receiptId))));
    }

    @GetMapping("/receipts/{receiptId}/draft")
    public ResponseEntity<ReceiptDraftResponse> getDraft(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.getDraft(new GetDraftQuery(principal.id(), receiptId))));
    }

    @GetMapping("/receipts/{receiptId}/preview")
    public ResponseEntity<PreviewInfo> getPreview(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.getPreview(new GetPreviewQuery(principal.id(), receiptId))));
    }

    @GetMapping("/receipts/{receiptId}/preview/content")
    public ResponseEntity<ByteArrayResource> getPreviewContent(
            @PathVariable("receiptId") UUID receiptId,
            @RequestParam("token") String token) {
        PreviewContentResult result = receiptOcrApplicationService.loadPreviewContent(receiptId, token);
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        try {
            mediaType = MediaType.parseMediaType(result.contentType());
        } catch (Exception ignored) {
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(result.fileName()).build().toString())
                .body(new ByteArrayResource(result.bytes()));
    }

    @PatchMapping("/drafts/{draftId}")
    @MutationAction("receipt.update_draft")
    public ResponseEntity<ReceiptDraftResponse> updateDraft(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("draftId") UUID draftId,
            @Valid @RequestBody UpdateDraftRequest request) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.updateDraft(new UpdateDraftCommand(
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
                request.items() != null ? request.items().stream().map(this::toCommand).toList() : null))));
    }

    @PostMapping("/drafts/{draftId}/confirm")
    @MutationAction("receipt.confirm_draft")
    public ResponseEntity<ConfirmDraftResponse> confirmDraft(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("draftId") UUID draftId,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ConfirmDraftRequest request) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.confirmDraft(new ConfirmDraftCommand(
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

    private DraftItemResult toCommand(DraftItemRequest request) {
        return new DraftItemResult(request.name(), request.qty(), request.unitPrice(), request.amount());
    }

    private RegisterUploadResponse toResponse(RegisterUploadResult result) {
        return new RegisterUploadResponse(
                result.receiptId(),
                result.receiptStatus(),
                new UploadInstruction(result.upload().method(), result.upload().url(), result.upload().contentType()),
                result.expiresAt());
    }

    private UploadBinaryResponse toResponse(UploadBinaryResult result) {
        return new UploadBinaryResponse(result.receiptId(), result.receiptStatus(), result.processingStage(), result.uploadedAt());
    }

    private RetryReceiptResponse toResponse(RetryReceiptResult result) {
        return new RetryReceiptResponse(result.receiptId(), result.receiptStatus(), result.processingStage(), result.jobId(), result.attemptNo());
    }

    private ReceiptListResponse toResponse(ReceiptOcrApplicationService.ListReceiptsResult result) {
        return new ReceiptListResponse(result.items().stream().map(this::toResponse).toList(), result.nextCursor());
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
                new FileInfo(result.file().fileName(), result.file().contentType(), result.file().sizeBytes()),
                result.preview() != null ? toResponse(result.preview()) : null,
                result.warnings().stream().map(this::toResponse).toList(),
                result.error() != null ? new ErrorInfo(result.error().code(), result.error().message()) : null,
                result.draftSummary() != null ? new DraftSummary(
                        result.draftSummary().draftId(),
                        result.draftSummary().merchantName(),
                        result.draftSummary().total(),
                        result.draftSummary().currency(),
                        result.draftSummary().updatedAt()) : null,
                result.audit() != null ? toResponse(result.audit()) : null,
                result.confirmedTransactionId(),
                result.retryable(),
                result.latestJob() != null ? new JobInfo(
                        result.latestJob().jobId(),
                        result.latestJob().jobStatus(),
                        result.latestJob().stage(),
                        result.latestJob().attemptNo(),
                        result.latestJob().errorCode(),
                        result.latestJob().errorMessage(),
                        result.latestJob().audit() != null ? toResponse(result.latestJob().audit()) : null,
                        result.latestJob().startedAt(),
                        result.latestJob().finishedAt()) : null);
    }

    private PreviewInfo toResponse(ReceiptOcrApplicationService.PreviewResult result) {
        return new PreviewInfo(result.url(), result.expiresAt(), result.contentType());
    }

    private DraftWarning toResponse(ReceiptOcrApplicationService.WarningResult result) {
        return new DraftWarning(result.code(), result.message());
    }

    private ProcessingAuditInfo toResponse(ReceiptOcrApplicationService.ProcessingAuditResult result) {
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
                result.items().stream().map(item -> new DraftItem(item.name(), item.qty(), item.unitPrice(), item.amount())).toList(),
                result.warnings().stream().map(this::toResponse).toList(),
                result.confidenceScore(),
                result.audit() != null ? toResponse(result.audit()) : null,
                result.version(),
                result.updatedAt(),
                result.editable());
    }

    private ConfirmDraftResponse toResponse(ReceiptConfirmResult result) {
        return new ConfirmDraftResponse(result.transactionId(), result.draftId(), result.receiptId(), result.receiptStatus());
    }
}
