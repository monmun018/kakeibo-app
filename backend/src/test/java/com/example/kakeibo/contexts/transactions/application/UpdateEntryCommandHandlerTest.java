package com.example.kakeibo.contexts.transactions.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import com.example.kakeibo.contexts.transactions.domain.EntryType;
import com.example.kakeibo.contexts.transactions.domain.LedgerAccountRef;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.PostedLedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UpdateEntryCommandHandlerTest {

    @Mock
    private LedgerEntryPort ledgerEntryPort;
    @Mock
    private TransactionAccountPort transactionAccountPort;
    @Mock
    private TransactionCategoryPort transactionCategoryPort;
    @Mock
    private LedgerCommandSupportService commandSupportService;
    @Mock
    private LedgerMutationProjectionCoordinator ledgerMutationProjectionCoordinator;

    @Test
    void handle_rejectsZeroIncomeAmountOnSingleEntryUpdate() {
        UpdateEntryCommandHandler updateEntryCommandHandler = new UpdateEntryCommandHandler(
                ledgerEntryPort,
                transactionAccountPort,
                transactionCategoryPort,
                commandSupportService,
                ledgerMutationProjectionCoordinator,
                new LedgerMutationService());
        UUID userId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        PostedLedgerEntry entry = new PostedLedgerEntry(
                entryId,
                userId,
                accountId,
                null,
                EntryType.INCOME,
                new BigDecimal("100"),
                Currency.JPY,
                LocalDate.of(2026, 3, 17),
                null,
                null,
                OffsetDateTime.now(),
                null,
                null);

        UpdateEntryCommand command = new UpdateEntryCommand(
                userId,
                "update-zero",
                entryId,
                accountId,
                null,
                null,
                TransactionType.INCOME,
                BigDecimal.ZERO,
                Currency.JPY,
                LocalDate.of(2026, 3, 17),
                "invalid");

        when(commandSupportService.normalizeCommandKey("update-zero")).thenReturn("update-zero");
        when(commandSupportService.existingResult(userId, "update-zero")).thenReturn(null);
        when(ledgerEntryPort.findActiveEntry(userId, entryId)).thenReturn(java.util.Optional.of(entry));
        when(transactionAccountPort.requireOwned(userId, accountId, "Account not found"))
                .thenReturn(wallet(accountId, userId, "JPY"));

        assertThatThrownBy(() -> updateEntryCommandHandler.handle(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amount must be positive");

        verify(ledgerEntryPort, never()).saveEntry(any());
        verify(ledgerMutationProjectionCoordinator, never()).rebuildAfterMutation(
                any(),
                any(),
                any());
    }

    private LedgerAccountRef wallet(UUID accountId, UUID userId, String currency) {
        return new LedgerAccountRef(
                accountId,
                userId,
                Currency.of(currency));
    }
}
