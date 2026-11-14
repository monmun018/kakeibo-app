package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

/** Application command requesting idempotent creation of an income, expense, opening-balance, or adjustment entry. */
public record RecordEntryCommand(
    UUID userId,
    String commandKey,
    UUID accountId,
    UUID categoryId,
    TransactionType entryType,
    BigDecimal amount,
    Currency currency,
    LocalDate txnDate,
    String note) {}
