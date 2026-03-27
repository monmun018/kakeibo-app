package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record RecordEntryCommand(
        UUID userId,
        String commandKey,
        UUID accountId,
        UUID categoryId,
        TransactionType entryType,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        String note) {
}
