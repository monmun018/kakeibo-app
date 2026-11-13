package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportCommitRequest;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportCommitResponse;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportHistoryDetailResponse;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportHistoryItem;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportHistoryPageResponse;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportItem;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportPreviewResponse;
import kakeibo.api.contract.imports.TransactionImportDtos.ImportWarning;
import kakeibo.api.contract.imports.TransactionImportDtos.Metadata;
import kakeibo.api.contract.imports.TransactionImportDtos.SkippedReason;
import kakeibo.api.contract.imports.TransactionImportDtos.Stats;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.CommitImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportCommitResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportMetadata;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportSourceFile;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportStats;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportWarningResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.PreviewImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.SkippedReasonResult;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryDetailQuery;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryDetailResult;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryQuery;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryResult;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Exposes authenticated PDF statement preview, commit, and retained-history HTTP contracts. */
@RestController
@RequestMapping("/transactions/import/pdf")
public class TransactionImportController {

    private final StatementImportCommandService commands;
    private final StatementImportQueryService queries;

    /** Creates the HTTP adapter over Statement Import's command and query boundaries. */
    public TransactionImportController(
            StatementImportCommandService commands, StatementImportQueryService queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** Parses an uploaded statement into a retained, reviewable preview owned by the caller. */
    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @MutationAction("import.preview")
    public ResponseEntity<ImportPreviewResponse> preview(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "profileHint", required = false) String profileHint,
            @RequestParam(value = "locale", required = false) String locale,
            @RequestParam(value = "defaultCurrency", required = false) String defaultCurrency,
            @RequestParam(value = "strictHeaderMatch", required = false) Boolean strictHeaderMatch,
            @RequestParam(value = "allowBalanceColumn", required = false) Boolean allowBalanceColumn) {
        return ResponseEntity.ok(
                toResponse(
                        commands.preview(
                                new PreviewImportCommand(
                                        principal.id(),
                                        toSourceFile(file),
                                        profileHint,
                                        locale,
                                        defaultCurrency,
                                        strictHeaderMatch,
                                        allowBalanceColumn))));
    }

    /** Commits selected rows from an owned active preview through the Statement command workflow. */
    @PostMapping("/commit")
    @MutationAction("import.commit")
    public ResponseEntity<ImportCommitResponse> commit(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ImportCommitRequest request) {
        return ResponseEntity.ok(
                toResponse(
                        commands.commit(
                                new CommitImportCommand(
                                        principal.id(),
                                        request.previewId(),
                                        request.accountId(),
                                        request.categoryId(),
                                        request.noteTemplate(),
                                        request.dedupeStrategy(),
                                        request.selectedRowIds(),
                                        request.idempotencyKey()))));
    }

    /** Returns one bounded page of retained previews owned by the authenticated caller. */
    @GetMapping("/history")
    public ResponseEntity<ImportHistoryPageResponse> history(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResponseEntity.ok(
                toResponse(queries.history(new ImportHistoryQuery(principal.id(), page, size))));
    }

    /** Returns full retained preview detail only when the requested session belongs to the caller. */
    @GetMapping("/history/{id}")
    public ResponseEntity<ImportHistoryDetailResponse> historyDetail(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        return ResponseEntity.ok(
                toResponse(queries.historyDetail(new ImportHistoryDetailQuery(principal.id(), id))));
    }

    /** Materializes the upload once so byte limits and parse failures remain application concerns. */
    private ImportSourceFile toSourceFile(MultipartFile file) {
        try {
            return new ImportSourceFile(
                    file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Maps the complete application preview without changing response field semantics. */
    private ImportPreviewResponse toResponse(ImportPreviewResult result) {
        return new ImportPreviewResponse(
                result.previewId(),
                result.parserVersion(),
                toResponse(result.metadata()),
                toResponse(result.stats()),
                result.items().stream().map(this::toResponse).toList(),
                result.warnings().stream().map(this::toResponse).toList());
    }

    /** Maps retained statement metadata to its public contract. */
    private Metadata toResponse(ImportMetadata result) {
        return new Metadata(
                result.accountLast4(),
                result.currency(),
                result.periodFrom(),
                result.periodTo(),
                result.rawTitle());
    }

    /** Maps parser counters to their public contract. */
    private Stats toResponse(ImportStats result) {
        return new Stats(
                result.pageCount(),
                result.rawLines(),
                result.bodyLines(),
                result.parsedRows(),
                result.warningsCount());
    }

    /** Maps one normalized review row to its public contract. */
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

    /** Maps one recoverable parse warning to its public contract. */
    private ImportWarning toResponse(ImportWarningResult result) {
        return new ImportWarning(result.code(), result.message(), result.rowIndex(), result.rawLine());
    }

    /** Maps commit counters and stable skip reasons to the mutation response. */
    private ImportCommitResponse toResponse(ImportCommitResult result) {
        return new ImportCommitResponse(
                result.created(),
                result.skipped(),
                result.warnings(),
                result.skippedReasons().stream().map(this::toResponse).toList());
    }

    /** Maps one stable row-level skip reason. */
    private SkippedReason toResponse(SkippedReasonResult result) {
        return new SkippedReason(result.rowId(), result.reason());
    }

    /** Maps a retained-session page without exposing persistence shapes. */
    private ImportHistoryPageResponse toResponse(ImportHistoryResult result) {
        return new ImportHistoryPageResponse(
                result.items().stream().map(this::toResponse).toList(),
                result.page(),
                result.size(),
                result.total());
    }

    /** Maps one retained-session summary. */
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

    /** Maps one owned retained-session detail and its original preview. */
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
