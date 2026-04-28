package com.example.kakeibo.contexts.transactions.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CashflowRangeResult(
        String baseCurrency,
        List<CashflowDayResult> days) {

    public record CashflowDayResult(
            LocalDate date,
            BigDecimal income,
            BigDecimal expense,
            BigDecimal net) {
    }
}
