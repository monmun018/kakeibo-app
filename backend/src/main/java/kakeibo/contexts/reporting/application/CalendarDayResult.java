package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Single-day calendar reporting projection containing totals, transfer count, and transaction items. */
public record CalendarDayResult(
    LocalDate date,
    BigDecimal income,
    BigDecimal expense,
    BigDecimal net,
    long transferCount,
    List<CalendarDayTransactionResult> items) {}
