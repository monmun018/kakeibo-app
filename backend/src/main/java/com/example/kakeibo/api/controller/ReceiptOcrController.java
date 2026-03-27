package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.AcceptedResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmDraftResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.CreateReceiptRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.CreateReceiptResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItem;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftItemRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.DraftWarning;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.JobSummary;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ProcessReceiptRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ProcessReceiptResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDraftResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptFeedbackRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptFileRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptStatusResponse;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.UpdateDraftRequest;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadTarget;
import com.example.kakeibo.api.contract.receipt.ReceiptOcrDtos.UploadFileResponse;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.CreateReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.DraftItemInput;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.DraftItemResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.DraftWarningResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.FeedbackCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetDraftQuery;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetReceiptQuery;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.JobSummaryResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ProcessReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptBinaryUpload;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptConfirmResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptCreatedResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptFileSpec;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptFileUploadResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptProcessQueuedResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptStatusResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UpdateDraftCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UploadFileCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UploadTargetResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.AcceptedResult;
import com.example.kakeibo.platform.observability.MutationAction;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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

    @PostMapping("/receipts")
    @MutationAction("receipt.create")
    public ResponseEntity<CreateReceiptResponse> createReceipt(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody CreateReceiptRequest request) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.createReceipt(new CreateReceiptCommand(
                principal.id(),
                request.files().stream().map(this::toCommand).toList()))));
    }

    @PostMapping("/receipts/{receiptId}/files/{fileId}")
    @MutationAction("receipt.upload_file")
    public ResponseEntity<UploadFileResponse> uploadFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @PathVariable("fileId") String fileId,
            @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.uploadFile(new UploadFileCommand(
                principal.id(),
                receiptId,
                fileId,
                toCommand(file)))));
    }

    @PostMapping("/receipts/{receiptId}/process")
    @MutationAction("receipt.process")
    public ResponseEntity<ProcessReceiptResponse> processReceipt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @RequestBody(required = false) ProcessReceiptRequest request) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.processReceipt(new ProcessReceiptCommand(
                principal.id(),
                receiptId,
                request != null ? request.forceReprocess() : null))));
    }

    @GetMapping("/receipts/{receiptId}")
    public ResponseEntity<ReceiptStatusResponse> getReceipt(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.getReceipt(new GetReceiptQuery(principal.id(), receiptId))));
    }

    @GetMapping("/receipts/{receiptId}/draft")
    public ResponseEntity<ReceiptDraftResponse> getDraft(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("receiptId") UUID receiptId) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.getDraft(new GetDraftQuery(principal.id(), receiptId))));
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
                request.accountId(),
                request.categoryId(),
                request.noteTemplate(),
                request.txnDateOverride()))));
    }

    @PostMapping("/receipts/{receiptId}/feedback")
    @MutationAction("receipt.feedback")
    public ResponseEntity<AcceptedResponse> feedback(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("receiptId") UUID receiptId,
            @Valid @RequestBody ReceiptFeedbackRequest request) {
        return ResponseEntity.ok(toResponse(receiptOcrApplicationService.feedback(new FeedbackCommand(
                principal.id(),
                receiptId,
                request.wrongField(),
                request.correctedValue(),
                request.note()))));
    }

    private ReceiptFileSpec toCommand(ReceiptFileRequest request) {
        return new ReceiptFileSpec(request.fileName(), request.contentType(), request.sizeBytes());
    }

    private ReceiptBinaryUpload toCommand(MultipartFile file) {
        try {
            return new ReceiptBinaryUpload(file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private DraftItemInput toCommand(DraftItemRequest request) {
        return new DraftItemInput(request.name(), request.qty(), request.unitPrice(), request.amount());
    }

    private CreateReceiptResponse toResponse(ReceiptCreatedResult result) {
        return new CreateReceiptResponse(
                result.receiptId(),
                result.status(),
                result.uploads().stream().map(this::toResponse).toList());
    }

    private UploadTarget toResponse(UploadTargetResult result) {
        return new UploadTarget(result.fileId(), result.fileName(), result.objectKey(), result.uploadUrl());
    }

    private UploadFileResponse toResponse(ReceiptFileUploadResult result) {
        return new UploadFileResponse(result.receiptId(), result.fileId(), result.status());
    }

    private ProcessReceiptResponse toResponse(ReceiptProcessQueuedResult result) {
        return new ProcessReceiptResponse(result.receiptId(), result.jobId(), result.status());
    }

    private ReceiptStatusResponse toResponse(ReceiptStatusResult result) {
        return new ReceiptStatusResponse(
                result.receiptId(),
                result.status(),
                result.ocrText(),
                result.ocrEngine(),
                result.ocrVersion(),
                result.latestJob() != null ? toResponse(result.latestJob()) : null);
    }

    private JobSummary toResponse(JobSummaryResult result) {
        return new JobSummary(
                result.jobId(),
                result.status(),
                result.stage(),
                result.stageLabel(),
                result.confidenceScore(),
                result.startedAt(),
                result.finishedAt(),
                result.parsedJson(),
                result.rawLlmOutput(),
                result.errorCode(),
                result.errorMessage());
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
                result.categorySuggestedId(),
                result.items().stream().map(this::toResponse).toList(),
                result.warnings().stream().map(this::toResponse).toList(),
                result.confidenceScore(),
                result.confirmed());
    }

    private DraftItem toResponse(DraftItemResult result) {
        return new DraftItem(result.name(), result.qty(), result.unitPrice(), result.amount());
    }

    private DraftWarning toResponse(DraftWarningResult result) {
        return new DraftWarning(result.code(), result.message());
    }

    private ConfirmDraftResponse toResponse(ReceiptConfirmResult result) {
        return new ConfirmDraftResponse(result.draftId(), result.transactionId(), result.status(), result.confirmedAt());
    }

    private AcceptedResponse toResponse(AcceptedResult result) {
        return new AcceptedResponse(result.status());
    }
}
