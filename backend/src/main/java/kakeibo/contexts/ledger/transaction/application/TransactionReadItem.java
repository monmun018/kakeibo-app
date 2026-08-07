package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.sharedkernel.domain.Currency;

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
    String postingStatus) {}
