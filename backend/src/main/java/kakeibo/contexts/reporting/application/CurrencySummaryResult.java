package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;
import kakeibo.sharedkernel.domain.Currency;

/** Monthly income, expense, net balance, and category breakdown for a single currency. */
public record CurrencySummaryResult(
    Currency currency,
    BigDecimal incomeTotal,
    BigDecimal expenseTotal,
    BigDecimal balance,
    List<CategorySummaryResult> byCategory) {}
