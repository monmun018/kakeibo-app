package com.example.kakeibo.contexts.transactions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.domain.EntryType;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.PostedLedgerEntry;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeleteEntryCommandHandlerTest {

    @Mock
    private LedgerEntryPort ledgerEntryPort;
    @Mock
    private LedgerCommandSupportService commandSupportService;
    @Mock
    private LedgerMutationProjectionCoordinator ledgerMutationProjectionCoordinator;

    @Test
    void handle_softDeletesEntryAndRebuildsProjection() {
        DeleteEntryCommandHandler deleteEntryCommandHandler = new DeleteEntryCommandHandler(
                ledgerEntryPort,
                commandSupportService,
                ledgerMutationProjectionCoordinator,
                new LedgerMutationService());
        UUID userId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        DeleteEntryCommand command = new DeleteEntryCommand(userId, "delete-key", entryId);

        PostedLedgerEntry entry = new PostedLedgerEntry(
                entryId,
                userId,
                UUID.randomUUID(),
                null,
                EntryType.EXPENSE,
                new java.math.BigDecimal("-100"),
                Currency.JPY,
                LocalDate.of(2026, 3, 8),
                null,
                null,
                OffsetDateTime.now().minusDays(1),
                null,
                null);

        when(commandSupportService.normalizeCommandKey("delete-key")).thenReturn("delete-key");
        when(commandSupportService.existingResult(userId, "delete-key")).thenReturn(null);
        when(ledgerEntryPort.findActiveEntry(userId, entryId)).thenReturn(Optional.of(entry));
        when(commandSupportService.persistCommandAndEvents(any(), any(), any(), any(), any(), any()))
                .thenReturn(new LedgerCommandResult(List.of(entryId), "delete-key", List.of(), OffsetDateTime.now()));

        LedgerCommandResult result = deleteEntryCommandHandler.handle(command);

        assertThat(result.entryIds()).containsExactly(entryId);
        verify(ledgerMutationProjectionCoordinator).rebuildAfterMutation(
                eq(userId),
                argThat(accountIds -> accountIds.contains(entry.accountId())),
                argThat(txnDates -> txnDates.contains(entry.txnDate())));
        verify(ledgerEntryPort).saveEntries(argThat(entries -> {
            PostedLedgerEntry candidate = entries.iterator().next();
            return candidate.id().equals(entryId)
                    && candidate.deletedAt() != null
                    && candidate.deleteBatchId() != null;
        }));
        verify(ledgerEntryPort, never()).findActiveTransferEntries(any(), any());
    }
}
