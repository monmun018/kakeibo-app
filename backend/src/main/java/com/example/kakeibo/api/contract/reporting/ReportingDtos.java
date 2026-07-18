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
            List<CurrencySummary> summaries,
            String baseCurrency,
            BigDecimal totalIncomeInBase,
            BigDecimal totalExpenseInBase) {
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
            long incomeCount,
            long expenseCount,
            long transactionCount,
            List<TopCategory> topCategories) {
    }

    public record TopCategory(
            UUID categoryId,
            String categoryName,
            String color,
            int transactionCount,
            BigDecimal amount) {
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

    public record NetWorthResponse(
            String baseCurrency,
            BigDecimal total,
            List<NetWorthAccount> accounts) {
    }

    public record NetWorthAccount(
            UUID accountId,
            String name,
            String type,
            String currency,
            String icon,
            String color,
            BigDecimal balance,
            BigDecimal balanceInBase) {
    }

    public record CashflowRangeResponse(
            String baseCurrency,
            List<CashflowDay> days) {
    }

    public record CashflowDay(
            LocalDate date,
            BigDecimal income,
            BigDecimal expense,
            BigDecimal net) {
    }
}
