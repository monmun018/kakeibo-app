package com.example.kakeibo.contexts.transactions.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecordTransferCommandHandlerTest {

    @Mock
    private TransactionAccountPort transactionAccountPort;
    @Mock
    private LedgerEntryPort ledgerEntryPort;
    @Mock
    private LedgerCommandSupportService commandSupportService;

    @Test
    void handle_rejectsNonPositiveTransferAmount() {
        RecordTransferCommandHandler recordTransferCommandHandler = new RecordTransferCommandHandler(
                transactionAccountPort,
                ledgerEntryPort,
                commandSupportService,
                new LedgerMutationService());
        UUID userId = UUID.randomUUID();
        RecordTransferCommand command = new RecordTransferCommand(
                userId,
                "transfer-zero",
                UUID.randomUUID(),
                UUID.randomUUID(),
                BigDecimal.ZERO,
                LocalDate.of(2026, 3, 17),
                "invalid");

        when(commandSupportService.normalizeCommandKey("transfer-zero")).thenReturn("transfer-zero");
        when(commandSupportService.existingResult(userId, "transfer-zero")).thenReturn(null);

        assertThatThrownBy(() -> recordTransferCommandHandler.handle(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amount must be positive");

        verify(transactionAccountPort, never()).requireOwned(command.userId(), command.fromAccountId(), "From account not found");
        verify(ledgerEntryPort, never()).saveNewEntries(any());
    }
}
