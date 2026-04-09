package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CalendarDayTransactionResult(
        UUID transactionId,
        ReadTransactionType type,
        UUID accountId,
        String accountName,
        UUID toAccountId,
        String toAccountName,
        UUID categoryId,
        String categoryName,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        String note,
        String postingStatus) {
}
