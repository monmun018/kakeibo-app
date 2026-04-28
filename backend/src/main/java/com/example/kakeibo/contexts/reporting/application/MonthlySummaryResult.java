package com.example.kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;

public record MonthlySummaryResult(
        List<CurrencySummaryResult> summaries,
        String baseCurrency,
        BigDecimal totalIncomeInBase,
        BigDecimal totalExpenseInBase) {
}
