package com.example.kakeibo.api.contract.reporting;

import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class ReportingDtos {

    public record MonthlySummaryResponse(
            List<CurrencySummary> summaries) {
    }

    public record CurrencySummary(
            Currency currency,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal,
            BigDecimal balance,
            List<CategorySummary> byCategory) {
    }

    public record CategorySummary(String categoryId, String name, CategoryType type, BigDecimal total) {
    }

    public record CalendarMonthResponse(
            String month,
            List<CalendarDayAggregate> days) {
    }

    public record CalendarDayAggregate(
            LocalDate date,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal,
            BigDecimal net,
            long transferCount,
            long transactionCount) {
    }

    public record CalendarDayResponse(
            LocalDate date,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal,
            BigDecimal net,
            long transferCount,
            List<CalendarDayTransaction> items) {
    }

    public record CalendarDayTransaction(
            UUID id,
            ReadTransactionType type,
            UUID accountId,
            String accountName,
            UUID toAccountId,
            String toAccountName,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String note,
            String postingStatus) {
    }
}
