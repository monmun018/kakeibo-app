package kakeibo.api.contract.reporting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.categories.CategoryTypeDto;
import kakeibo.api.contract.common.CurrencyDto;
import kakeibo.api.contract.transactions.TransactionTypeDto;

public class ReportingDtos {

    public record MonthlySummaryResponse(
            List<CurrencySummary> summaries,
            String baseCurrency,
            BigDecimal totalIncomeInBase,
            BigDecimal totalExpenseInBase,
            List<BaseCategorySummary> categoryRankingInBase) {}

    /**
     * Aggregated expense category summary in the user's base currency.
     *
     * @param categoryId unique identifier of the category
     * @param categoryName display name of the category
     * @param color visual hex color representation of the category
     * @param totalInBase aggregated expense amount converted to user's base currency
     * @param share fraction of total base-currency expenses attributed to this category
     */
    public record BaseCategorySummary(
            UUID categoryId,
            String categoryName,
            String color,
            BigDecimal totalInBase,
            BigDecimal share) {}

    public record CurrencySummary(
            CurrencyDto currency,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal,
            BigDecimal balance,
            List<CategorySummary> byCategory) {}

    public record CategorySummary(
            String categoryId, String name, CategoryTypeDto type, BigDecimal total) {}

    public record CalendarMonthResponse(String month, List<CalendarDayAggregate> days) {}

    public record CalendarDayAggregate(
            LocalDate date,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal,
            BigDecimal net,
            long transferCount,
            long incomeCount,
            long expenseCount,
            long transactionCount,
            List<TopCategory> topCategories) {}

    public record TopCategory(
            UUID categoryId,
            String categoryName,
            String color,
            int transactionCount,
            BigDecimal amount) {}

    public record CalendarDayResponse(
            LocalDate date,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal,
            BigDecimal net,
            long transferCount,
            List<CalendarDayTransaction> items) {}

    public record CalendarDayTransaction(
            UUID id,
            TransactionTypeDto type,
            UUID accountId,
            String accountName,
            UUID toAccountId,
            String toAccountName,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            CurrencyDto currency,
            LocalDate txnDate,
            String note,
            String postingStatus,
            String originKind,
            String originAccountName,
            String originTransferDirection) {}

    public record NetWorthResponse(
            String baseCurrency, BigDecimal total, List<NetWorthAccount> accounts) {}

    public record NetWorthAccount(
            UUID accountId,
            String name,
            String type,
            String currency,
            String icon,
            String color,
            BigDecimal balance,
            BigDecimal balanceInBase) {}

    public record CashflowRangeResponse(String baseCurrency, List<CashflowDay> days) {}

    public record CashflowDay(
            LocalDate date, BigDecimal income, BigDecimal expense, BigDecimal net) {}
}
