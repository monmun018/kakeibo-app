package kakeibo.contexts.ledger.finance.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Explicit form facts; the authenticated owner and economic transaction kinds are server-owned. */
public record FinanceCommand(
    String commandKey,
    Long expectedVersion,
    UUID targetId,
    UUID accountId,
    UUID toAccountId,
    BigDecimal amount,
    BigDecimal fee,
    UUID feeCategoryId,
    LocalDate date,
    String counterparty,
    String direction,
    String currency,
    LocalDate dueDate,
    Integer closingDay,
    Integer dueDay,
    String note,
    String revision,
    UUID transactionId,
    String kind,
    Boolean openingOnly) {}
