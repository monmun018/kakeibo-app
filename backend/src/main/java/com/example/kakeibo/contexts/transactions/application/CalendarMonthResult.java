package com.example.kakeibo.contexts.transactions.application;

import java.util.List;

public record CalendarMonthResult(String month, List<CalendarDayAggregateResult> days) {
}
