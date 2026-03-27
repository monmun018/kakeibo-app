package com.example.kakeibo.contexts.transactions.application;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CalendarDayAggregateResult(
        LocalDate date,
        BigDecimal income,
        BigDecimal expense,
        BigDecimal net,
        long transferCount,
        int transactionCount) {
}
