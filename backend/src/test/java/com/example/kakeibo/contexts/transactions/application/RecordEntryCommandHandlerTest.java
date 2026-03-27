package com.example.kakeibo.contexts.transactions.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecordEntryCommandHandlerTest {

    @Mock
    private TransactionAccountPort transactionAccountPort;
    @Mock
    private TransactionCategoryPort transactionCategoryPort;
    @Mock
    private LedgerEntryPort ledgerEntryPort;
    @Mock
    private LedgerCommandSupportService commandSupportService;

    @Test
    void handle_rejectsNonPositiveIncomeAmount() {
        RecordEntryCommandHandler recordEntryCommandHandler = new RecordEntryCommandHandler(
                transactionAccountPort,
                transactionCategoryPort,
                ledgerEntryPort,
                commandSupportService,
                new LedgerMutationService());
        UUID userId = UUID.randomUUID();
        RecordEntryCommand command = new RecordEntryCommand(
                userId,
                "record-income-zero",
                UUID.randomUUID(),
                null,
                TransactionType.INCOME,
                BigDecimal.ZERO,
                Currency.JPY,
                LocalDate.of(2026, 3, 17),
                "invalid");

        when(commandSupportService.normalizeCommandKey("record-income-zero")).thenReturn("record-income-zero");
        when(commandSupportService.existingResult(userId, "record-income-zero")).thenReturn(null);

        assertThatThrownBy(() -> recordEntryCommandHandler.handle(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amount must be positive");

        verify(transactionAccountPort, never()).requireOwned(command.userId(), command.accountId(), "Account not found");
        verify(ledgerEntryPort, never()).saveNewEntries(any());
    }

    @Test
    void handle_rejectsZeroAdjustmentAmount() {
        RecordEntryCommandHandler recordEntryCommandHandler = new RecordEntryCommandHandler(
                transactionAccountPort,
                transactionCategoryPort,
                ledgerEntryPort,
                commandSupportService,
                new LedgerMutationService());
        UUID userId = UUID.randomUUID();
        RecordEntryCommand command = new RecordEntryCommand(
                userId,
                "record-adjustment-zero",
                UUID.randomUUID(),
                null,
                TransactionType.ADJUSTMENT,
                BigDecimal.ZERO,
                Currency.JPY,
                LocalDate.of(2026, 3, 17),
                "invalid");

        when(commandSupportService.normalizeCommandKey("record-adjustment-zero")).thenReturn("record-adjustment-zero");
        when(commandSupportService.existingResult(userId, "record-adjustment-zero")).thenReturn(null);

        assertThatThrownBy(() -> recordEntryCommandHandler.handle(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("adjustment amount must be non-zero");

        verify(transactionAccountPort, never()).requireOwned(command.userId(), command.accountId(), "Account not found");
        verify(ledgerEntryPort, never()).saveNewEntries(any());
    }
}
