package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.domain.LedgerAccountRef;
import com.example.kakeibo.contexts.transactions.domain.LedgerDomainEvent;
import com.example.kakeibo.contexts.transactions.domain.LedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.LedgerEventFactory;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.LedgerTransaction;
import com.example.kakeibo.contexts.transactions.domain.Money;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordTransferCommandHandler {

    private final TransactionAccountPort transactionAccountPort;
    private final LedgerEntryPort ledgerEntryPort;
    private final LedgerCommandSupportService commandSupportService;
    private final LedgerMutationService ledgerMutationService;

    public RecordTransferCommandHandler(
            TransactionAccountPort transactionAccountPort,
            LedgerEntryPort ledgerEntryPort,
            LedgerCommandSupportService commandSupportService,
            LedgerMutationService ledgerMutationService) {
        this.transactionAccountPort = transactionAccountPort;
        this.ledgerEntryPort = ledgerEntryPort;
        this.commandSupportService = commandSupportService;
        this.ledgerMutationService = ledgerMutationService;
    }

    @Transactional
    public LedgerCommandResult handle(RecordTransferCommand command) {
        String commandKey = commandSupportService.normalizeCommandKey(command.commandKey());
        LedgerCommandResult existing = commandSupportService.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }
        ledgerMutationService.validateTransferAmountRequested(command.amount());

        LedgerAccountRef fromWallet = transactionAccountPort.requireOwned(command.userId(), command.fromAccountId(), "From account not found");
        LedgerAccountRef toWallet = transactionAccountPort.requireOwned(command.userId(), command.toAccountId(), "To account not found");

        OffsetDateTime now = OffsetDateTime.now();
        LedgerTransaction transfer = ledgerMutationService.recordTransfer(
                UUID.randomUUID(),
                fromWallet,
                toWallet,
                new Money(command.amount(), fromWallet.currency()),
                command.txnDate(),
                command.note(),
                now);

        ledgerEntryPort.saveNewEntries(transfer.entries());
        LedgerDomainEvent event = LedgerEventFactory.transferRecorded(command.userId(), transfer.id(), transfer.entries());
        return commandSupportService.persistCommandAndEvents(
                command.userId(),
                "RECORD_TRANSFER",
                commandKey,
                transfer.entries().stream().map(LedgerEntry::id).toList(),
                List.of(event),
                now);
    }
}
