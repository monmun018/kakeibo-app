package com.example.kakeibo.contexts.transactions.application;
import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.domain.LedgerDomainEvent;
import com.example.kakeibo.contexts.transactions.domain.LedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.LedgerEventFactory;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.LedgerTransaction;
import com.example.kakeibo.contexts.transactions.domain.Money;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordEntryCommandHandler {

    private final TransactionAccountPort transactionAccountPort;
    private final TransactionCategoryPort transactionCategoryPort;
    private final LedgerEntryPort ledgerEntryPort;
    private final LedgerCommandSupportService commandSupportService;
    private final LedgerMutationService ledgerMutationService;

    public RecordEntryCommandHandler(
            TransactionAccountPort transactionAccountPort,
            TransactionCategoryPort transactionCategoryPort,
            LedgerEntryPort ledgerEntryPort,
            LedgerCommandSupportService commandSupportService,
            LedgerMutationService ledgerMutationService) {
        this.transactionAccountPort = transactionAccountPort;
        this.transactionCategoryPort = transactionCategoryPort;
        this.ledgerEntryPort = ledgerEntryPort;
        this.commandSupportService = commandSupportService;
        this.ledgerMutationService = ledgerMutationService;
    }

    @Transactional
    public LedgerCommandResult handle(RecordEntryCommand command) {
        String commandKey = commandSupportService.normalizeCommandKey(command.commandKey());
        LedgerCommandResult existing = commandSupportService.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        TransactionType transactionType = command.entryType();
        if (transactionType == null || (!transactionType.isSingleWallet() && transactionType != TransactionType.OPENING_BALANCE)) {
            throw new IllegalArgumentException("entryType must be INCOME, EXPENSE, ADJUSTMENT or OPENING_BALANCE");
        }
        ledgerMutationService.validateRecordSingleEntry(transactionType, command.amount());
        com.example.kakeibo.contexts.transactions.domain.LedgerAccountRef walletAccount =
                transactionAccountPort.requireOwned(command.userId(), command.accountId(), "Account not found");

        UUID categoryId = null;
        if (command.categoryId() != null) {
            TransactionCategoryPort.OwnedCategory category = transactionCategoryPort.requireOwned(command.userId(), command.categoryId());
            CategoryType categoryType = category.type();
            if (transactionType == TransactionType.EXPENSE && categoryType == CategoryType.INCOME) {
                throw new IllegalArgumentException("Category type mismatch");
            }
            if ((transactionType == TransactionType.INCOME || transactionType == TransactionType.OPENING_BALANCE)
                    && categoryType == CategoryType.EXPENSE) {
                throw new IllegalArgumentException("Category type mismatch");
            }
            categoryId = category.id();
        }

        OffsetDateTime now = OffsetDateTime.now();
        LedgerTransaction transaction = ledgerMutationService.recordSingleEntry(
                UUID.randomUUID(),
                walletAccount,
                categoryId,
                transactionType,
                new Money(command.amount(), command.currency()),
                command.txnDate(),
                command.note(),
                now);
        LedgerEntry entry = transaction.entries().getFirst();

        ledgerEntryPort.saveNewEntries(List.of(entry));
        LedgerDomainEvent event = LedgerEventFactory.entryRecorded(entry);
        return commandSupportService.persistCommandAndEvents(
                command.userId(),
                transactionType.name(),
                commandKey,
                List.of(entry.id()),
                List.of(event),
                now);
    }
}
