package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Gap-filled daily cashflow projection across a date range expressed in {@code baseCurrency}. */
public record CashflowRangeResult(String baseCurrency, List<CashflowDayResult> days) {

    /** Income, expense, and net cashflow totals for a single date. */
    public record CashflowDayResult(
            LocalDate date, BigDecimal income, BigDecimal expense, BigDecimal net) {}
}
