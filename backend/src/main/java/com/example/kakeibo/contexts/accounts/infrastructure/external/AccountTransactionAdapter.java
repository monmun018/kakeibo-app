package com.example.kakeibo.contexts.accounts.infrastructure.external;

import com.example.kakeibo.contexts.accounts.application.port.AccountTransactionPort;
import com.example.kakeibo.contexts.transactions.application.RecordEntryCommand;
import com.example.kakeibo.contexts.transactions.application.TransactionApplicationService;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AccountTransactionAdapter implements AccountTransactionPort {

    private final TransactionApplicationService transactionApplicationService;
    private final TransactionRepository transactionRepository;

    public AccountTransactionAdapter(
            TransactionApplicationService transactionApplicationService,
            TransactionRepository transactionRepository) {
        this.transactionApplicationService = transactionApplicationService;
        this.transactionRepository = transactionRepository;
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
        transactionApplicationService.recordEntry(new RecordEntryCommand(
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

    @Override
    public BigDecimal currentNetEffect(UUID accountId) {
        BigDecimal effect = transactionRepository.sumNetEffectByAccountId(accountId);
        return effect != null ? effect : BigDecimal.ZERO;
    }
}
