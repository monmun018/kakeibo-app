package kakeibo.contexts.reporting.application;

import java.util.List;

/** Calendar-month reporting projection grouping daily aggregates for {@code month}. */
public record CalendarMonthResult(String month, List<CalendarDayAggregateResult> days) {}
