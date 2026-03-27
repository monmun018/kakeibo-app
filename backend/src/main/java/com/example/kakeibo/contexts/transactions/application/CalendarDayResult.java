package com.example.kakeibo.contexts.transactions.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CalendarDayResult(
        LocalDate date,
        BigDecimal income,
        BigDecimal expense,
        BigDecimal net,
        long transferCount,
        List<CalendarDayTransactionResult> items) {
}
