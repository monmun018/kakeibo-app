package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Aggregated income, expense, net cashflow, transaction counts, and top categories for one calendar day. */
public record CalendarDayAggregateResult(
    LocalDate date,
    BigDecimal income,
    BigDecimal expense,
    BigDecimal net,
    long transferCount,
    long incomeCount,
    long expenseCount,
    int transactionCount,
    List<TopCategoryResult> topCategories) {}
