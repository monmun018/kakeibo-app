package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.PostedLedgerEntry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeleteEntryCommandHandler {

    private final LedgerEntryPort ledgerEntryPort;
    private final LedgerCommandSupportService commandSupportService;
    private final LedgerMutationProjectionCoordinator ledgerMutationProjectionCoordinator;
    private final LedgerMutationService ledgerMutationService;

    public DeleteEntryCommandHandler(
            LedgerEntryPort ledgerEntryPort,
            LedgerCommandSupportService commandSupportService,
            LedgerMutationProjectionCoordinator ledgerMutationProjectionCoordinator,
            LedgerMutationService ledgerMutationService) {
        this.ledgerEntryPort = ledgerEntryPort;
        this.commandSupportService = commandSupportService;
        this.ledgerMutationProjectionCoordinator = ledgerMutationProjectionCoordinator;
        this.ledgerMutationService = ledgerMutationService;
    }

    @Transactional
    public LedgerCommandResult handle(DeleteEntryCommand command) {
        String commandKey = commandSupportService.normalizeCommandKey(command.commandKey());
        LedgerCommandResult existing = commandSupportService.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        PostedLedgerEntry entry = ledgerEntryPort.findActiveEntry(command.userId(), command.entryId())
                .orElseThrow(() -> new NotFoundException("Entry not found"));

        List<PostedLedgerEntry> entriesToDelete = entry.transferGroupId() != null
                ? ledgerEntryPort.findActiveTransferEntries(command.userId(), entry.transferGroupId())
                : List.of(entry);

        List<UUID> deletedEntryIds = entriesToDelete.stream().map(PostedLedgerEntry::id).toList();
        OffsetDateTime now = OffsetDateTime.now();
        UUID deleteBatchId = UUID.randomUUID();
        LedgerMutationService.DeleteMutation mutation = ledgerMutationService.deleteEntries(entriesToDelete, now, deleteBatchId);
        ledgerEntryPort.saveEntries(mutation.deletedEntries());
        ledgerMutationProjectionCoordinator.rebuildAfterMutation(
                command.userId(),
                mutation.affectedAccountIds(),
                mutation.affectedTxnDates());

        return commandSupportService.persistCommandAndEvents(
                command.userId(),
                "DELETE_ENTRY",
                commandKey,
                deletedEntryIds,
                List.of(),
                now);
    }
}
