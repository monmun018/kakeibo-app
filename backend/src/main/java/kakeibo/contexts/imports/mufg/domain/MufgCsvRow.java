package kakeibo.contexts.imports.mufg.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Carries parsed MUFG CSV row data with derived display and direction facts. */
public record MufgCsvRow(
    int rowNumber,
    LocalDate txnDate,
    String summary,
    String details,
    BigDecimal paymentAmount,
    BigDecimal depositAmount,
    BigDecimal runningBalance,
    String memo,
    String fundsStatus,
    String direction,
    BigDecimal amount,
    String baseDirection,
    String counterpartyName) {}
