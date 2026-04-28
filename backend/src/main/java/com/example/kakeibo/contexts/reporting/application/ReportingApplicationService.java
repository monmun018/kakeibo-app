package com.example.kakeibo.contexts.reporting.application;

import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.reporting.application.port.MonthlySnapshotStorePort.CategorySnapshot;
import com.example.kakeibo.contexts.reporting.application.port.MonthlySnapshotStorePort.CurrencySnapshot;
import com.example.kakeibo.contexts.reporting.application.port.ReportingCategoryPort;
import com.example.kakeibo.contexts.reporting.application.port.ReportingReadPort;
import com.example.kakeibo.contexts.transactions.application.CalendarDayResult;
import com.example.kakeibo.contexts.transactions.application.CalendarMonthResult;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.contexts.transactions.application.CalendarDayQueryHandler;
import com.example.kakeibo.contexts.transactions.application.CalendarMonthQueryHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportingApplicationService {

    private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;
    private final ReportingReadPort reportingReadPort;
    private final ReportingCategoryPort reportingCategoryPort;
    private final CalendarMonthQueryHandler calendarMonthQueryHandler;
    private final CalendarDayQueryHandler calendarDayQueryHandler;
    private final NetWorthQueryHandler netWorthQueryHandler;
    private final com.example.kakeibo.contexts.transactions.application.CashflowRangeQueryHandler cashflowRangeQueryHandler;
    private final FxConversionService fxConversionService;
    private final IdentityUserAccessPort identityUserAccessPort;

    public ReportingApplicationService(
            MonthlyReportSnapshotApplicationService monthlyReportSnapshotService,
            ReportingReadPort reportingReadPort,
            ReportingCategoryPort reportingCategoryPort,
            CalendarMonthQueryHandler calendarMonthQueryHandler,
            CalendarDayQueryHandler calendarDayQueryHandler,
            NetWorthQueryHandler netWorthQueryHandler,
            com.example.kakeibo.contexts.transactions.application.CashflowRangeQueryHandler cashflowRangeQueryHandler,
            FxConversionService fxConversionService,
            IdentityUserAccessPort identityUserAccessPort) {
        this.monthlyReportSnapshotService = monthlyReportSnapshotService;
        this.reportingReadPort = reportingReadPort;
        this.reportingCategoryPort = reportingCategoryPort;
        this.calendarMonthQueryHandler = calendarMonthQueryHandler;
        this.calendarDayQueryHandler = calendarDayQueryHandler;
        this.netWorthQueryHandler = netWorthQueryHandler;
        this.cashflowRangeQueryHandler = cashflowRangeQueryHandler;
        this.fxConversionService = fxConversionService;
        this.identityUserAccessPort = identityUserAccessPort;
    }

    private String resolveBaseCurrency(UUID userId) {
        return identityUserAccessPort.findById(userId)
                .map(user -> user.baseCurrency() != null && !user.baseCurrency().isBlank()
                        ? user.baseCurrency().trim().toUpperCase()
                        : fxConversionService.baseCurrency())
                .orElseGet(fxConversionService::baseCurrency);
    }

    private MonthlySummaryResult withBaseTotals(
            UUID userId, List<CurrencySummaryResult> summaries) {
        String baseCurrency = resolveBaseCurrency(userId);
        BigDecimal totalIncome = BigDecimal.ZERO;
        BigDecimal totalExpense = BigDecimal.ZERO;
        for (CurrencySummaryResult summary : summaries) {
            String currencyCode = summary.currency().code();
            totalIncome = totalIncome.add(fxConversionService.convert(
                    safe(summary.incomeTotal()), currencyCode, baseCurrency));
            totalExpense = totalExpense.add(fxConversionService.convert(
                    safe(summary.expenseTotal()), currencyCode, baseCurrency));
        }
        return new MonthlySummaryResult(summaries, baseCurrency, totalIncome, totalExpense);
    }

    @Transactional(readOnly = true)
    public NetWorthResult netWorth(UUID userId) {
        return netWorthQueryHandler.handle(userId);
    }

    @Transactional(readOnly = true)
    public com.example.kakeibo.contexts.transactions.application.CashflowRangeResult cashflowRange(
            UUID userId, LocalDate from, LocalDate to) {
        return cashflowRangeQueryHandler.handle(userId, from, to);
    }

    @Transactional(readOnly = true)
    public MonthlySummaryResult monthlySummary(UUID userId, YearMonth month) {
        List<CurrencySnapshot> currencySnapshots = monthlyReportSnapshotService.currencySnapshots(userId, month);
        List<CurrencySummaryResult> summaries = currencySnapshots.isEmpty()
                ? monthlySummaryFromReadModel(userId, month)
                : monthlySummaryFromSnapshots(userId, month, currencySnapshots);
        return withBaseTotals(userId, summaries);
    }

    @Transactional(readOnly = true)
    public CalendarMonthResult calendarMonth(
            UUID userId, YearMonth month, UUID accountId, UUID categoryId, ReadTransactionType type) {
        return calendarMonthQueryHandler.handle(userId, month, accountId, categoryId, type);
    }

    @Transactional(readOnly = true)
    public CalendarDayResult calendarDay(
            UUID userId, LocalDate date, UUID accountId, UUID categoryId, ReadTransactionType type) {
        return calendarDayQueryHandler.handle(userId, date, accountId, categoryId, type);
    }

    private List<CurrencySummaryResult> monthlySummaryFromSnapshots(
            UUID userId,
            YearMonth month,
            List<CurrencySnapshot> currencySnapshots) {
        List<CategorySnapshot> categorySnapshots = monthlyReportSnapshotService.categorySnapshots(userId, month);
        Map<String, List<CategorySummaryResult>> byCurrency = categorySnapshots.stream()
                .collect(Collectors.groupingBy(
                        CategorySnapshot::currency,
                        Collectors.mapping(
                                snapshot -> new CategorySummaryResult(
                                        snapshot.categoryId().toString(),
                                        snapshot.categoryName(),
                                        CategoryType.of(snapshot.categoryType()),
                                        snapshot.totalAmount()),
                                Collectors.toList())));

        List<CurrencySummaryResult> summaries = currencySnapshots.stream()
                .map(snapshot -> {
                    BigDecimal income = safe(snapshot.incomeTotal());
                    BigDecimal expense = safe(snapshot.expenseTotal());
                    BigDecimal balance = income.subtract(expense);
                    List<CategorySummaryResult> categorySummaries = byCurrency.getOrDefault(snapshot.currency(), List.of());
                    return new CurrencySummaryResult(
                            Currency.of(snapshot.currency()),
                            income,
                            expense,
                            balance,
                            categorySummaries);
                })
                .toList();

        return summaries;
    }

    private List<CurrencySummaryResult> monthlySummaryFromReadModel(UUID userId, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<ReportingReadPort.ReportingTransactionRow> txs = reportingReadPort.findForMonth(userId, from, to);

        Map<UUID, ReportingCategoryPort.CategoryView> categoriesById = reportingCategoryPort.listByUser(userId)
                .stream()
                .collect(Collectors.toMap(ReportingCategoryPort.CategoryView::id, category -> category));

        Map<String, List<ReportingReadPort.ReportingTransactionRow>> byCurrency = txs.stream()
                .collect(Collectors.groupingBy(tx -> tx.currency().code()));

        List<CurrencySummaryResult> summaries = byCurrency.entrySet().stream()
                .map(entry -> {
                    String currency = entry.getKey();
                    List<ReportingReadPort.ReportingTransactionRow> currencyTxs = entry.getValue();

                    BigDecimal income = currencyTxs.stream()
                            .filter(tx -> ReadTransactionType.of(tx.type()) == ReadTransactionType.INCOME)
                            .map(ReportingReadPort.ReportingTransactionRow::amount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    BigDecimal expense = currencyTxs.stream()
                            .filter(tx -> ReadTransactionType.of(tx.type()) == ReadTransactionType.EXPENSE)
                            .map(ReportingReadPort.ReportingTransactionRow::amount)
                            .map(BigDecimal::abs)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    Map<UUID, CategorySummaryResult> byCategory = new LinkedHashMap<>();
                    for (ReportingReadPort.ReportingTransactionRow tx : currencyTxs) {
                        if (tx.categoryId() == null) {
                            continue;
                        }
                        ReportingCategoryPort.CategoryView category = categoriesById.get(tx.categoryId());
                        String categoryName = category != null ? category.name() : "Unknown";
                        CategoryType categoryType = category != null
                                ? CategoryType.of(category.type())
                                : (ReadTransactionType.of(tx.type()) == ReadTransactionType.EXPENSE
                                        ? CategoryType.EXPENSE
                                        : CategoryType.INCOME);
                        CategorySummaryResult existing = byCategory.get(tx.categoryId());
                        if (existing == null) {
                            byCategory.put(
                                    tx.categoryId(),
                                    new CategorySummaryResult(
                                            tx.categoryId().toString(),
                                            categoryName,
                                            categoryType,
                                            tx.amount()));
                        } else {
                            byCategory.put(
                                    tx.categoryId(),
                                    new CategorySummaryResult(
                                            existing.categoryId(),
                                            existing.name(),
                                            existing.type(),
                                            existing.total().add(tx.amount())));
                        }
                    }

                    BigDecimal balance = income.subtract(expense);
                    return new CurrencySummaryResult(
                            Currency.of(currency),
                            income,
                            expense,
                            balance,
                            List.copyOf(byCategory.values()));
                })
                .toList();

        return summaries;
    }

    private BigDecimal safe(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
