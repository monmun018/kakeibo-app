package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import com.example.kakeibo.contexts.transactions.domain.EntryType;
import com.example.kakeibo.contexts.transactions.domain.LedgerAccountRef;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.PostedLedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UpdateEntryCommandHandler {

    private final LedgerEntryPort ledgerEntryPort;
    private final TransactionAccountPort transactionAccountPort;
    private final TransactionCategoryPort transactionCategoryPort;
    private final LedgerCommandSupportService commandSupportService;
    private final LedgerMutationProjectionCoordinator ledgerMutationProjectionCoordinator;
    private final LedgerMutationService ledgerMutationService;

    public UpdateEntryCommandHandler(
            LedgerEntryPort ledgerEntryPort,
            TransactionAccountPort transactionAccountPort,
            TransactionCategoryPort transactionCategoryPort,
            LedgerCommandSupportService commandSupportService,
            LedgerMutationProjectionCoordinator ledgerMutationProjectionCoordinator,
            LedgerMutationService ledgerMutationService) {
        this.ledgerEntryPort = ledgerEntryPort;
        this.transactionAccountPort = transactionAccountPort;
        this.transactionCategoryPort = transactionCategoryPort;
        this.commandSupportService = commandSupportService;
        this.ledgerMutationProjectionCoordinator = ledgerMutationProjectionCoordinator;
        this.ledgerMutationService = ledgerMutationService;
    }

    @Transactional
    public LedgerCommandResult handle(UpdateEntryCommand command) {
        String commandKey = commandSupportService.normalizeCommandKey(command.commandKey());
        LedgerCommandResult existing = commandSupportService.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        PostedLedgerEntry entry = ledgerEntryPort.findActiveEntry(command.userId(), command.entryId())
                .orElseThrow(() -> new NotFoundException("Entry not found"));

        if (entry.transferGroupId() != null) {
            return updateTransfer(command, entry, commandKey);
        }
        return updateSingleEntry(command, entry, commandKey);
    }

    private LedgerCommandResult updateSingleEntry(UpdateEntryCommand command, PostedLedgerEntry entry, String commandKey) {
        TransactionType currentType = entry.entryType().toTransactionType();
        TransactionType nextType = command.entryType() != null ? command.entryType() : currentType;

        UUID accountId = command.accountId() != null ? command.accountId() : entry.accountId();
        LedgerAccountRef account = transactionAccountPort.requireOwned(command.userId(), accountId, "Account not found");

        UUID categoryId = command.categoryId() != null ? command.categoryId() : entry.categoryId();
        validateCategory(command.userId(), categoryId, nextType);

        LedgerMutationService.SingleEntryMutation mutation = ledgerMutationService.updateSingleEntry(
                entry,
                account,
                categoryId,
                nextType,
                command.amount(),
                command.currency(),
                command.txnDate(),
                command.note());
        ledgerEntryPort.saveEntry(mutation.updatedEntry());

        ledgerMutationProjectionCoordinator.rebuildAfterMutation(
                command.userId(),
                mutation.affectedAccountIds(),
                mutation.affectedTxnDates());

        OffsetDateTime now = OffsetDateTime.now();
        return commandSupportService.persistCommandAndEvents(
                command.userId(),
                "UPDATE_ENTRY",
                commandKey,
                List.of(mutation.updatedEntry().id()),
                List.of(),
                now);
    }

    private LedgerCommandResult updateTransfer(UpdateEntryCommand command, PostedLedgerEntry entry, String commandKey) {
        List<PostedLedgerEntry> transferEntries =
                ledgerEntryPort.findActiveTransferEntries(command.userId(), entry.transferGroupId());
        PostedLedgerEntry transferOut = transferEntries.stream()
                .filter(candidate -> candidate.entryType() == EntryType.TRANSFER_OUT)
                .findFirst()
                .orElse(entry);
        PostedLedgerEntry transferIn = transferEntries.stream()
                .filter(candidate -> candidate.entryType() == EntryType.TRANSFER_IN)
                .findFirst()
                .orElse(entry);

        UUID fromAccountId = command.accountId() != null ? command.accountId() : transferOut.accountId();
        UUID toAccountId = command.toAccountId() != null ? command.toAccountId() : transferIn.accountId();

        LedgerAccountRef fromAccount = transactionAccountPort.requireOwned(command.userId(), fromAccountId, "From account not found");
        LedgerAccountRef toAccount = transactionAccountPort.requireOwned(command.userId(), toAccountId, "To account not found");
        if (command.currency() != null && command.currency() != fromAccount.currency()) {
            throw new IllegalArgumentException("Transfer currency must match account currency");
        }

        LedgerMutationService.TransferMutation mutation = ledgerMutationService.updateTransfer(
                transferEntries,
                fromAccount,
                toAccount,
                command.amount(),
                command.txnDate(),
                command.note());
        ledgerEntryPort.saveEntries(mutation.updatedEntries());
        ledgerMutationProjectionCoordinator.rebuildAfterMutation(
                command.userId(),
                mutation.affectedAccountIds(),
                mutation.affectedTxnDates());

        OffsetDateTime now = OffsetDateTime.now();
        return commandSupportService.persistCommandAndEvents(
                command.userId(),
                "UPDATE_ENTRY",
                commandKey,
                mutation.updatedEntries().stream().map(PostedLedgerEntry::id).toList(),
                List.of(),
                now);
    }

    private void validateCategory(UUID userId, UUID categoryId, TransactionType transactionType) {
        if (categoryId == null) {
            return;
        }
        TransactionCategoryPort.OwnedCategory category = transactionCategoryPort.requireOwned(userId, categoryId);
        CategoryType categoryType = category.type();
        if (transactionType == TransactionType.EXPENSE && categoryType == CategoryType.INCOME) {
            throw new IllegalArgumentException("Category type mismatch");
        }
        if ((transactionType == TransactionType.INCOME || transactionType == TransactionType.OPENING_BALANCE)
                && categoryType == CategoryType.EXPENSE) {
            throw new IllegalArgumentException("Category type mismatch");
        }
    }
}
