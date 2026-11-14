package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Query service for calendar month and calendar day reporting projections. */
@Service
public class CalendarQueryService {

    private static final int TOP_CATEGORIES_LIMIT = 3;

    private final TransactionQueryRepository transactionReadPort;
    private final ReportingCategoryQuery reportingCategoryQuery;
    private final AccountQueryService accountQueries;

    public CalendarQueryService(
            TransactionQueryRepository transactionReadPort,
            ReportingCategoryQuery reportingCategoryQuery,
            AccountQueryService accountQueries) {
        this.transactionReadPort = transactionReadPort;
        this.reportingCategoryQuery = reportingCategoryQuery;
        this.accountQueries = accountQueries;
    }

    /**
     * Builds the aggregated calendar month view with daily totals and top expense categories.
     *
     * @param userId user identifier
     * @param month target calendar month
     * @param accountId optional account filter
     * @param categoryId optional category filter
     * @param type optional transaction type filter
     * @return calendar month summary result
     */
    @Transactional(readOnly = true)
    public CalendarMonthResult calendarMonth(
            UUID userId, YearMonth month, UUID accountId, UUID categoryId, TransactionType type) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        List<TransactionQueryRepository.ReadTransactionRow> txs =
                transactionReadPort.findForCalendar(userId, from, to, accountId, categoryId, type);

        Map<UUID, ReportingCategoryQuery.CategoryView> categoriesById =
                reportingCategoryQuery.listByUser(userId).stream()
                        .collect(
                                Collectors.toMap(ReportingCategoryQuery.CategoryView::id, category -> category));

        Map<LocalDate, List<TransactionQueryRepository.ReadTransactionRow>> byDay =
                txs.stream()
                        .collect(Collectors.groupingBy(TransactionQueryRepository.ReadTransactionRow::txnDate));

        List<CalendarDayAggregateResult> days =
                byDay.entrySet().stream()
                        .map(entry -> buildDay(entry.getKey(), entry.getValue(), categoriesById))
                        .sorted((a, b) -> a.date().compareTo(b.date()))
                        .toList();
        return new CalendarMonthResult(month.toString(), days);
    }

    /**
     * Retrieves detailed transaction item projections for a single calendar day.
     *
     * @param userId user identifier
     * @param date target calendar date
     * @param accountId optional account filter
     * @param categoryId optional category filter
     * @param type optional transaction type filter
     * @return detailed calendar day transaction items
     */
    @Transactional(readOnly = true)
    public CalendarDayResult calendarDay(
            UUID userId, LocalDate date, UUID accountId, UUID categoryId, TransactionType type) {
        List<TransactionQueryRepository.ReadTransactionRow> txs =
                transactionReadPort.findForCalendar(userId, date, date, accountId, categoryId, type);

        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        long transferCount = 0;
        for (TransactionQueryRepository.ReadTransactionRow tx : txs) {
            if ("account_deletion_transfer".equalsIgnoreCase(tx.originKind())) {
                continue;
            }
            switch (tx.type()) {
                case INCOME -> income = income.add(tx.amount());
                case EXPENSE -> expense = expense.add(tx.amount().abs());
                default -> transferCount++;
            }
        }

        Map<UUID, String> accountNames =
                accountQueries.listByUser(new ListAccountsQuery(userId)).stream()
                        .collect(
                                Collectors.toMap(
                                        AccountQueryService.AccountResult::id,
                                        AccountQueryService.AccountResult::name));
        Map<UUID, String> categoryNames =
                reportingCategoryQuery.listByUser(userId).stream()
                        .collect(
                                Collectors.toMap(
                                        ReportingCategoryQuery.CategoryView::id,
                                        ReportingCategoryQuery.CategoryView::name));

        List<CalendarDayTransactionResult> items =
                txs.stream()
                        .sorted(
                                Comparator.comparing(TransactionQueryRepository.ReadTransactionRow::createdAt)
                                        .reversed())
                        .map(
                                tx ->
                                        new CalendarDayTransactionResult(
                                                tx.transactionId(),
                                                tx.type(),
                                                tx.accountId(),
                                                accountNames.getOrDefault(tx.accountId(), tx.accountId().toString()),
                                                tx.toAccountId(),
                                                tx.toAccountId() != null
                                                        ? accountNames.getOrDefault(
                                                                tx.toAccountId(), tx.toAccountId().toString())
                                                        : null,
                                                tx.categoryId(),
                                                tx.categoryId() != null
                                                        ? categoryNames.getOrDefault(
                                                                tx.categoryId(), tx.categoryId().toString())
                                                        : null,
                                                tx.amount(),
                                                tx.currency(),
                                                tx.txnDate(),
                                                tx.note(),
                                                tx.postingStatus(),
                                                tx.originKind(),
                                                tx.originAccountName(),
                                                tx.originTransferDirection()))
                        .toList();

        return new CalendarDayResult(
                date, income, expense, income.subtract(expense), transferCount, items);
    }

    private CalendarDayAggregateResult buildDay(
            LocalDate date,
            List<TransactionQueryRepository.ReadTransactionRow> rows,
            Map<UUID, ReportingCategoryQuery.CategoryView> categoriesById) {
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        long transferCount = 0;
        long incomeCount = 0;
        long expenseCount = 0;
        Map<UUID, CategoryAccumulator> byCategory = new LinkedHashMap<>();
        for (TransactionQueryRepository.ReadTransactionRow tx : rows) {
            if ("account_deletion_transfer".equalsIgnoreCase(tx.originKind())) {
                continue;
            }
            switch (tx.type()) {
                case INCOME -> {
                    income = income.add(tx.amount());
                    incomeCount++;
                }
                case EXPENSE -> {
                    expense = expense.add(tx.amount().abs());
                    expenseCount++;
                    UUID txCategoryId = tx.categoryId();
                    if (txCategoryId != null) {
                        byCategory
                                .computeIfAbsent(txCategoryId, CategoryAccumulator::new)
                                .add(tx.amount().abs());
                    }
                }
                default -> transferCount++;
            }
        }
        List<TopCategoryResult> top =
                byCategory.values().stream()
                        .sorted(
                                Comparator.comparing(CategoryAccumulator::amount, Comparator.reverseOrder())
                                        .thenComparing(CategoryAccumulator::categoryId))
                        .limit(TOP_CATEGORIES_LIMIT)
                        .map(
                                acc -> {
                                    ReportingCategoryQuery.CategoryView view = categoriesById.get(acc.categoryId);
                                    String name = view != null ? view.name() : "";
                                    String color = view != null ? view.color() : null;
                                    return new TopCategoryResult(acc.categoryId, name, color, acc.count, acc.amount);
                                })
                        .toList();
        return new CalendarDayAggregateResult(
                date,
                income,
                expense,
                income.subtract(expense),
                transferCount,
                incomeCount,
                expenseCount,
                rows.size(),
                top);
    }

    private static final class CategoryAccumulator {
        private final UUID categoryId;
        private BigDecimal amount = BigDecimal.ZERO;
        private int count = 0;

        CategoryAccumulator(UUID categoryId) {
            this.categoryId = categoryId;
        }

        void add(BigDecimal value) {
            amount = amount.add(value);
            count++;
        }

        UUID categoryId() {
            return categoryId;
        }

        BigDecimal amount() {
            return amount;
        }
    }
}
