package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record TransactionReadItem(
        UUID transactionId,
        ReadTransactionType type,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        UUID accountId,
        UUID toAccountId,
        UUID categoryId,
        String counterpartyName,
        String note,
        String postingStatus) {
}
