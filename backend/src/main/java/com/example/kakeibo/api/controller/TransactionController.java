package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.transactions.LedgerTransactionDtos.CommandResponse;
import com.example.kakeibo.api.contract.transactions.LedgerTransactionDtos.DeleteEntryRequest;
import com.example.kakeibo.api.contract.transactions.LedgerTransactionDtos.RecordEntryRequest;
import com.example.kakeibo.api.contract.transactions.LedgerTransactionDtos.RecordTransferRequest;
import com.example.kakeibo.api.contract.transactions.LedgerTransactionDtos.TransactionReadResponse;
import com.example.kakeibo.api.contract.transactions.LedgerTransactionDtos.UpdateEntryRequest;
import com.example.kakeibo.api.contract.common.PageDtos.PageResponse;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.contexts.transactions.application.DeleteEntryCommand;
import com.example.kakeibo.contexts.transactions.application.LedgerCommandResult;
import com.example.kakeibo.contexts.transactions.application.LedgerTransactionApplicationService;
import com.example.kakeibo.contexts.transactions.application.RecordEntryCommand;
import com.example.kakeibo.contexts.transactions.application.RecordTransferCommand;
import com.example.kakeibo.contexts.transactions.application.TransactionReadItem;
import com.example.kakeibo.contexts.transactions.application.UpdateEntryCommand;
import com.example.kakeibo.contexts.transactions.application.PageResult;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.platform.observability.MutationAction;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/transactions")
public class TransactionController {

    private final LedgerTransactionApplicationService ledgerTransactionApplicationService;

    public TransactionController(LedgerTransactionApplicationService ledgerTransactionApplicationService) {
        this.ledgerTransactionApplicationService = ledgerTransactionApplicationService;
    }

    @PostMapping
    @MutationAction("transactions.record_entry")
    public ResponseEntity<CommandResponse> recordEntry(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RecordEntryRequest request) {
        LedgerCommandResult result = ledgerTransactionApplicationService.recordEntry(new RecordEntryCommand(
                principal.id(),
                request.commandKey(),
                request.accountId(),
                request.categoryId(),
                request.entryType(),
                request.amount(),
                request.currency(),
                request.txnDate(),
                request.note()));
        return ResponseEntity.ok(toResponse(result));
    }

    @PostMapping("/transfers")
    @MutationAction("transactions.record_transfer")
    public ResponseEntity<CommandResponse> recordTransfer(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RecordTransferRequest request) {
        LedgerCommandResult result = ledgerTransactionApplicationService.recordTransfer(new RecordTransferCommand(
                principal.id(),
                request.commandKey(),
                request.fromAccountId(),
                request.toAccountId(),
                request.amount(),
                request.txnDate(),
                request.note()));
        return ResponseEntity.ok(toResponse(result));
    }

    @PatchMapping("/{entryId}")
    @MutationAction("transactions.update_entry")
    public ResponseEntity<CommandResponse> updateEntry(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("entryId") UUID entryId,
            @Valid @RequestBody UpdateEntryRequest request) {
        LedgerCommandResult result = ledgerTransactionApplicationService.updateEntry(new UpdateEntryCommand(
                principal.id(),
                request.commandKey(),
                entryId,
                request.accountId(),
                request.toAccountId(),
                request.categoryId(),
                request.entryType(),
                request.amount(),
                request.currency(),
                request.txnDate(),
                request.note()));
        return ResponseEntity.ok(toResponse(result));
    }

    @PostMapping("/{entryId}/delete")
    @MutationAction("transactions.delete_entry")
    public ResponseEntity<Void> deleteEntry(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("entryId") UUID entryId,
            @Valid @RequestBody DeleteEntryRequest request) {
        ledgerTransactionApplicationService.deleteEntry(new DeleteEntryCommand(
                principal.id(),
                request.commandKey(),
                entryId));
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
        LocalDate fromDate = parseDate(from);
        LocalDate toDate = parseDate(to);
        ReadTransactionType normalizedType = normalizeType(type);

        PageResult<TransactionReadItem> result = ledgerTransactionApplicationService.listTransactions(
                principal.id(),
                fromDate,
                toDate,
                accountId,
                categoryId,
                normalizedType,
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
                item.entryId(),
                item.type(),
                item.amount(),
                item.currency(),
                item.txnDate(),
                item.accountId(),
                item.categoryId(),
                item.note(),
                item.transferGroupId());
    }

    private CommandResponse toResponse(LedgerCommandResult result) {
        return new CommandResponse(
                result.entryIds(),
                result.commandKey(),
                result.ledgerEventIds(),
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
