package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CalendarDayReadItem(
        UUID entryId,
        ReadTransactionType type,
        UUID accountId,
        String accountName,
        UUID categoryId,
        String categoryName,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        String note,
        UUID transferGroupId) {
}
