package com.example.kakeibo.contexts.accounts.infrastructure.external;

import com.example.kakeibo.contexts.accounts.application.port.AccountLedgerPort;
import com.example.kakeibo.contexts.transactions.application.LedgerTransactionApplicationService;
import com.example.kakeibo.contexts.transactions.application.RecordEntryCommand;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AccountLedgerAdapter implements AccountLedgerPort {

    private final LedgerTransactionApplicationService ledgerTransactionApplicationService;

    public AccountLedgerAdapter(LedgerTransactionApplicationService ledgerTransactionApplicationService) {
        this.ledgerTransactionApplicationService = ledgerTransactionApplicationService;
    }

    @Override
    public void recordEntry(
            UUID userId,
            UUID accountId,
            TransactionType entryType,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String note,
            String commandPrefix) {
        ledgerTransactionApplicationService.recordEntry(new RecordEntryCommand(
                userId,
                "sys-" + commandPrefix + "-" + UUID.randomUUID(),
                accountId,
                null,
                entryType,
                amount,
                currency,
                txnDate,
                note));
    }
}
