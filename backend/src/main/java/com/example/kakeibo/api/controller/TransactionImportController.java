package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportCommitRequest;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportCommitResponse;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportHistoryDetailResponse;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportHistoryItem;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportHistoryPageResponse;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportItem;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportPreviewResponse;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.ImportWarning;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.Metadata;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.SkippedReason;
import com.example.kakeibo.api.contract.imports.TransactionImportDtos.Stats;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.platform.observability.MutationAction;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.CommitImportCommand;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportCommitResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportMetadata;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportPreviewResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportSourceFile;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportStats;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportWarningResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailQuery;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryQuery;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.PreviewImportCommand;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.SkippedReasonResult;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;

@RestController
@RequestMapping("/transactions/import/pdf")
public class TransactionImportController {

    private final TransactionImportApplicationService transactionImportApplicationService;

    public TransactionImportController(TransactionImportApplicationService transactionImportApplicationService) {
        this.transactionImportApplicationService = transactionImportApplicationService;
    }

    @PostMapping("/preview")
    @MutationAction("import.preview")
    public ResponseEntity<ImportPreviewResponse> preview(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "profileHint", required = false) String profileHint,
            @RequestParam(value = "locale", required = false) String locale,
            @RequestParam(value = "defaultCurrency", required = false) String defaultCurrency,
            @RequestParam(value = "strictHeaderMatch", required = false) Boolean strictHeaderMatch,
            @RequestParam(value = "allowBalanceColumn", required = false) Boolean allowBalanceColumn) {
        return ResponseEntity.ok(toResponse(transactionImportApplicationService.preview(new PreviewImportCommand(
                principal.id(),
                toSourceFile(file),
                profileHint,
                locale,
                defaultCurrency,
                strictHeaderMatch,
                allowBalanceColumn))));
    }

    @PostMapping("/commit")
    @MutationAction("import.commit")
    public ResponseEntity<ImportCommitResponse> commit(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody ImportCommitRequest request) {
        return ResponseEntity.ok(toResponse(transactionImportApplicationService.commit(new CommitImportCommand(
                principal.id(),
                request.previewId(),
                request.accountId(),
                request.categoryId(),
                request.noteTemplate(),
                request.dedupeStrategy(),
                request.selectedRowIds(),
                request.idempotencyKey()))));
    }

    @GetMapping("/history")
    public ResponseEntity<ImportHistoryPageResponse> history(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResponseEntity.ok(toResponse(transactionImportApplicationService.history(new ImportHistoryQuery(principal.id(), page, size))));
    }

    @GetMapping("/history/{id}")
    public ResponseEntity<ImportHistoryDetailResponse> historyDetail(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") UUID id) {
        return ResponseEntity.ok(toResponse(transactionImportApplicationService.historyDetail(new ImportHistoryDetailQuery(principal.id(), id))));
    }

    private ImportSourceFile toSourceFile(MultipartFile file) {
        try {
            return new ImportSourceFile(file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private ImportPreviewResponse toResponse(ImportPreviewResult result) {
        return new ImportPreviewResponse(
                result.previewId(),
                result.parserVersion(),
                toResponse(result.metadata()),
                toResponse(result.stats()),
                result.items().stream().map(this::toResponse).toList(),
                result.warnings().stream().map(this::toResponse).toList());
    }

    private Metadata toResponse(ImportMetadata result) {
        return new Metadata(
                result.accountLast4(),
                result.currency(),
                result.periodFrom(),
                result.periodTo(),
                result.rawTitle());
    }

    private Stats toResponse(ImportStats result) {
        return new Stats(
                result.pageCount(),
                result.rawLines(),
                result.bodyLines(),
                result.parsedRows(),
                result.warningsCount());
    }

    private ImportItem toResponse(ImportItemResult result) {
        return new ImportItem(
                result.id(),
                result.txnDate(),
                result.description(),
                result.amountSigned(),
                result.currency(),
                result.type(),
                result.runningBalance(),
                result.rawLine());
    }

    private ImportWarning toResponse(ImportWarningResult result) {
        return new ImportWarning(result.code(), result.message(), result.rowIndex(), result.rawLine());
    }

    private ImportCommitResponse toResponse(ImportCommitResult result) {
        return new ImportCommitResponse(
                result.created(),
                result.skipped(),
                result.warnings(),
                result.skippedReasons().stream().map(this::toResponse).toList());
    }

    private SkippedReason toResponse(SkippedReasonResult result) {
        return new SkippedReason(result.rowId(), result.reason());
    }

    private ImportHistoryPageResponse toResponse(ImportHistoryResult result) {
        return new ImportHistoryPageResponse(
                result.items().stream().map(this::toResponse).toList(),
                result.page(),
                result.size(),
                result.total());
    }

    private ImportHistoryItem toResponse(ImportHistoryItemResult result) {
        return new ImportHistoryItem(
                result.id(),
                result.parserVersion(),
                result.profile(),
                result.accountId(),
                result.title(),
                result.currency(),
                result.parsedRows(),
                result.warningsCount(),
                result.createdAt(),
                result.expiresAt());
    }

    private ImportHistoryDetailResponse toResponse(ImportHistoryDetailResult result) {
        return new ImportHistoryDetailResponse(
                result.id(),
                result.parserVersion(),
                result.profile(),
                result.accountId(),
                result.createdAt(),
                result.expiresAt(),
                toResponse(result.preview()));
    }
}
