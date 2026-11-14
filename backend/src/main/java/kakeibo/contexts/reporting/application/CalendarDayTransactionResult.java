package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

/** Transaction item projection for calendar-day reporting, including transfer, posting-status, and origin fields. */
public record CalendarDayTransactionResult(
    UUID transactionId,
    TransactionType type,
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
    String postingStatus,
    String originKind,
    String originAccountName,
    String originTransferDirection) {}
