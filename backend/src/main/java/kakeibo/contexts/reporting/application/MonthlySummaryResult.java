package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Aggregates monthly income and expense figures per currency and converted to the user's base
 * currency.
 *
 * @param summaries per-currency breakdown of income, expenses, and category totals
 * @param baseCurrency user's configured base currency code
 * @param totalIncomeInBase grand total income converted to base currency
 * @param totalExpenseInBase grand total expenses converted to base currency
 * @param categoryRankingInBase top expense categories aggregated and ranked in base currency
 */
public record MonthlySummaryResult(
    List<CurrencySummaryResult> summaries,
    String baseCurrency,
    BigDecimal totalIncomeInBase,
    BigDecimal totalExpenseInBase,
    List<BaseCategorySummaryResult> categoryRankingInBase) {}
