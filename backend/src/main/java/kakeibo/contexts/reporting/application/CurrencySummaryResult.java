package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;
import kakeibo.sharedkernel.domain.Currency;

public record CurrencySummaryResult(
    Currency currency,
    BigDecimal incomeTotal,
    BigDecimal expenseTotal,
    BigDecimal balance,
    List<CategorySummaryResult> byCategory) {}
