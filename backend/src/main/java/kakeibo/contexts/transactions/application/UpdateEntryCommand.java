package kakeibo.contexts.transactions.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.transactions.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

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
    String note) {}
