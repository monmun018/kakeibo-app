package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import kakeibo.api.contract.common.PageDtos.PageResponse;
import kakeibo.api.contract.transactions.TransactionDtos.DeleteTransactionRequest;
import kakeibo.api.contract.transactions.TransactionDtos.TransactionMutationRequest;
import kakeibo.api.contract.transactions.TransactionDtos.TransactionMutationResponse;
import kakeibo.api.contract.transactions.TransactionDtos.TransactionReadResponse;
import kakeibo.api.contract.transactions.TransactionDtos.TransactionSourceSummaryDto;
import kakeibo.api.contract.transactions.TransactionTypeDto;
import kakeibo.api.mapper.CurrencyMapper;
import kakeibo.contexts.imports.mufg.application.MufgImportService;
import kakeibo.contexts.ledger.transaction.application.DeleteEntryCommand;
import kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery;
import kakeibo.contexts.ledger.transaction.application.PageResult;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.RecordTransferCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandResult;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionReadItem;
import kakeibo.contexts.ledger.transaction.application.UpdateEntryCommand;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/transactions")
public class TransactionController {

    private final TransactionCommands transactionCommands;
    private final TransactionQueryService transactionQueries;
    private final TransactionSourceRepository sources;
    private final MufgImportService mufgImportService;

    public TransactionController(
            TransactionCommands transactionCommands,
            TransactionQueryService transactionQueries,
            TransactionSourceRepository sources,
            MufgImportService mufgImportService) {
        this.transactionCommands = transactionCommands;
        this.transactionQueries = transactionQueries;
        this.sources = sources;
        this.mufgImportService = mufgImportService;
    }

    @PostMapping("/{transactionId}/reset-from-source")
    @MutationAction("transactions.reset_from_source")
    public ResponseEntity<TransactionReadResponse> resetFromSource(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("transactionId") UUID transactionId) {
        TransactionSource source =
                sources
                        .find(transactionId)
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Transaction is not linked to a bank import source"));
        if (source.providerCode() == null || source.sourceDocumentRef() == null) {
            throw new IllegalArgumentException("Transaction does not carry bank source provenance");
        }
        TransactionReadItem item = transactionQueries.get(principal.id(), transactionId);
        mufgImportService.resetFromSource(
                principal.id(), item.accountId(), transactionId, source.sourceDocumentRef());
        TransactionReadItem updated = transactionQueries.get(principal.id(), transactionId);
        return ResponseEntity.ok(toResponse(updated));
    }

    @PostMapping
    @MutationAction("transactions.create")
    public ResponseEntity<TransactionMutationResponse> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody TransactionMutationRequest request) {
        TransactionCommandResult result =
                request.type() == TransactionTypeDto.TRANSFER
                        ? transactionCommands.recordTransfer(
                                new RecordTransferCommand(
                                        principal.id(),
                                        request.commandKey(),
                                        request.accountId(),
                                        request.toAccountId(),
                                        request.amount(),
                                        request.txnDate(),
                                        request.note()))
                        : transactionCommands.recordEntry(
                                new RecordEntryCommand(
                                        principal.id(),
                                        request.commandKey(),
                                        request.accountId(),
                                        request.categoryId(),
                                        request.toCommandType(),
                                        request.amount(),
                                        CurrencyMapper.toDomain(request.currency()),
                                        request.txnDate(),
                                        request.note()));
        return ResponseEntity.ok(toResponse(result));
    }

    @PatchMapping("/{transactionId}")
    @MutationAction("transactions.update")
    public ResponseEntity<TransactionMutationResponse> update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("transactionId") UUID transactionId,
            @Valid @RequestBody TransactionMutationRequest request) {
        TransactionCommandResult result =
                transactionCommands.updateEntry(
                        new UpdateEntryCommand(
                                principal.id(),
                                request.commandKey(),
                                transactionId,
                                request.accountId(),
                                request.toAccountId(),
                                request.categoryId(),
                                request.toCommandType(),
                                request.amount(),
                                CurrencyMapper.toDomain(request.currency()),
                                request.txnDate(),
                                request.note(),
                                Boolean.TRUE.equals(request.confirmSourceUnlock())));
        return ResponseEntity.ok(toResponse(result));
    }

    @PostMapping("/{transactionId}/delete")
    @MutationAction("transactions.delete")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("transactionId") UUID transactionId,
            @Valid @RequestBody DeleteTransactionRequest request) {
        transactionCommands.deleteEntry(
                new DeleteEntryCommand(principal.id(), request.commandKey(), transactionId));
        return ResponseEntity.noContent().build();
    }

    /**
     * Retrieves a single transaction by ID for the authenticated owner.
     *
     * @param principal authenticated user principal
     * @param transactionId unique identifier of the target transaction
     * @return transaction projection details, or 404 if not found
     */
    @GetMapping("/{transactionId}")
    public ResponseEntity<TransactionReadResponse> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("transactionId") UUID transactionId) {
        // Step 1: Query transaction projection scoped to authenticated user
        TransactionReadItem item = transactionQueries.get(principal.id(), transactionId);

        // Step 2: Map domain projection to read response DTO
        return ResponseEntity.ok(toResponse(item));
    }

    @GetMapping
    public ResponseEntity<PageResponse<TransactionReadResponse>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to,
            @RequestParam(name = "accountId", required = false) UUID accountId,
            @RequestParam(name = "categoryId", required = false) UUID categoryId,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "query", required = false) String query,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        int pageSize = Math.min(size, 100);
        PageResult<TransactionReadItem> result =
                transactionQueries.list(
                        new ListTransactionsQuery(
                                principal.id(),
                                parseDate(from),
                                parseDate(to),
                                accountId,
                                categoryId,
                                normalizeType(type),
                                normalizeQuery(query),
                                page,
                                pageSize));
        return ResponseEntity.ok(
                new PageResponse<>(
                        result.items().stream().map(this::toResponse).toList(),
                        result.page(),
                        result.size(),
                        result.total()));
    }

    private TransactionReadResponse toResponse(TransactionReadItem item) {
        TransactionSourceSummaryDto sourceDto =
                item.source() != null
                        ? new TransactionSourceSummaryDto(
                                item.source().providerCode(),
                                item.source().providerKey(),
                                item.source().mode(),
                                item.source().resetAvailable())
                        : null;
        return new TransactionReadResponse(
                item.transactionId(),
                kakeibo.api.mapper.TransactionTypeMapper.toRead(item.type()),
                item.amount(),
                CurrencyMapper.toDto(item.currency()),
                item.txnDate(),
                item.accountId(),
                item.toAccountId(),
                item.categoryId(),
                item.counterpartyName(),
                item.note(),
                item.postingStatus(),
                sourceDto,
                item.originKind(),
                item.originAccountId(),
                item.originAccountName(),
                item.originTransferDirection(),
                item.originOperationId(),
                item.originConvertedAt());
    }

    private TransactionMutationResponse toResponse(TransactionCommandResult result) {
        return new TransactionMutationResponse(
                result.transactionId(), result.commandKey(), result.acceptedAt());
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Invalid date format, expected ISO yyyy-MM-dd: " + raw, ex);
        }
    }

    private kakeibo.contexts.ledger.transaction.domain.TransactionType normalizeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return kakeibo.api.mapper.TransactionTypeMapper.toDomain(TransactionTypeDto.of(raw));
    }

    /** Trims non-blank query strings and collapses empty or whitespace-only inputs to null. */
    private String normalizeQuery(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
