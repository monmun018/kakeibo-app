package kakeibo.contexts.reporting.application;

import java.util.List;

public record CalendarMonthResult(String month, List<CalendarDayAggregateResult> days) {}
