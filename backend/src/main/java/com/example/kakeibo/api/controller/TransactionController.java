package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.common.PageDtos.PageResponse;
import com.example.kakeibo.api.contract.transactions.TransactionDtos.DeleteTransactionRequest;
import com.example.kakeibo.api.contract.transactions.TransactionDtos.TransactionMutationRequest;
import com.example.kakeibo.api.contract.transactions.TransactionDtos.TransactionMutationResponse;
import com.example.kakeibo.api.contract.transactions.TransactionDtos.TransactionReadResponse;
import com.example.kakeibo.contexts.transactions.application.DeleteEntryCommand;
import com.example.kakeibo.contexts.transactions.application.PageResult;
import com.example.kakeibo.contexts.transactions.application.RecordEntryCommand;
import com.example.kakeibo.contexts.transactions.application.RecordTransferCommand;
import com.example.kakeibo.contexts.transactions.application.TransactionApplicationService;
import com.example.kakeibo.contexts.transactions.application.TransactionCommandResult;
import com.example.kakeibo.contexts.transactions.application.TransactionReadItem;
import com.example.kakeibo.contexts.transactions.application.UpdateEntryCommand;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.platform.observability.MutationAction;
import com.example.kakeibo.platform.security.UserPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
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

    private final TransactionApplicationService transactionApplicationService;

    public TransactionController(TransactionApplicationService transactionApplicationService) {
        this.transactionApplicationService = transactionApplicationService;
    }

    @PostMapping
    @MutationAction("transactions.create")
    public ResponseEntity<TransactionMutationResponse> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody TransactionMutationRequest request) {
        TransactionCommandResult result = request.type() == ReadTransactionType.TRANSFER
                ? transactionApplicationService.recordTransfer(new RecordTransferCommand(
                        principal.id(),
                        request.commandKey(),
                        request.accountId(),
                        request.toAccountId(),
                        request.amount(),
                        request.txnDate(),
                        request.note()))
                : transactionApplicationService.recordEntry(new RecordEntryCommand(
                        principal.id(),
                        request.commandKey(),
                        request.accountId(),
                        request.categoryId(),
                        request.toCommandType(),
                        request.amount(),
                        request.currency(),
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
        TransactionCommandResult result = transactionApplicationService.updateEntry(new UpdateEntryCommand(
                principal.id(),
                request.commandKey(),
                transactionId,
                request.accountId(),
                request.toAccountId(),
                request.categoryId(),
                request.toCommandType(),
                request.amount(),
                request.currency(),
                request.txnDate(),
                request.note()));
        return ResponseEntity.ok(toResponse(result));
    }

    @PostMapping("/{transactionId}/delete")
    @MutationAction("transactions.delete")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("transactionId") UUID transactionId,
            @Valid @RequestBody DeleteTransactionRequest request) {
        transactionApplicationService.deleteEntry(new DeleteEntryCommand(
                principal.id(),
                request.commandKey(),
                transactionId));
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public ResponseEntity<PageResponse<TransactionReadResponse>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to,
            @RequestParam(name = "accountId", required = false) UUID accountId,
            @RequestParam(name = "categoryId", required = false) UUID categoryId,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        int pageSize = Math.min(size, 100);
        PageResult<TransactionReadItem> result = transactionApplicationService.listTransactions(
                principal.id(),
                parseDate(from),
                parseDate(to),
                accountId,
                categoryId,
                normalizeType(type),
                page,
                pageSize);
        return ResponseEntity.ok(new PageResponse<>(
                result.items().stream().map(this::toResponse).toList(),
                result.page(),
                result.size(),
                result.total()));
    }

    private TransactionReadResponse toResponse(TransactionReadItem item) {
        return new TransactionReadResponse(
                item.transactionId(),
                item.type(),
                item.amount(),
                item.currency(),
                item.txnDate(),
                item.accountId(),
                item.toAccountId(),
                item.categoryId(),
                item.counterpartyName(),
                item.note(),
                item.postingStatus());
    }

    private TransactionMutationResponse toResponse(TransactionCommandResult result) {
        return new TransactionMutationResponse(
                result.transactionId(),
                result.commandKey(),
                result.acceptedAt());
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid date format, expected ISO yyyy-MM-dd: " + raw, ex);
        }
    }

    private ReadTransactionType normalizeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return ReadTransactionType.of(raw);
    }
}
