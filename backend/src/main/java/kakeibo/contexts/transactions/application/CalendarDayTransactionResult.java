package kakeibo.contexts.transactions.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.transactions.domain.ReadTransactionType;
import kakeibo.sharedkernel.domain.Currency;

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
    String postingStatus) {}
