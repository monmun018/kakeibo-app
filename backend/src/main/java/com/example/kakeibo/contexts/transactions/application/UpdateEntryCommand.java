package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record UpdateEntryCommand(
        UUID userId,
        String commandKey,
        UUID transactionId,
        UUID accountId,
        UUID toAccountId,
        UUID categoryId,
        TransactionType entryType,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        String note) {
}
