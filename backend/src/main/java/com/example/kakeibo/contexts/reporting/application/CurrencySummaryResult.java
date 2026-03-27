package com.example.kakeibo.contexts.reporting.application;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.util.List;

public record CurrencySummaryResult(
        Currency currency,
        BigDecimal incomeTotal,
        BigDecimal expenseTotal,
        BigDecimal balance,
        List<CategorySummaryResult> byCategory) {
}
