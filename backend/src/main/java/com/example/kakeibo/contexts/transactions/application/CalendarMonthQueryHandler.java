package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.reporting.application.port.ReportingCategoryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CalendarMonthQueryHandler {

    private static final int TOP_CATEGORIES_LIMIT = 3;

    private final TransactionReadPort transactionReadPort;
    private final ReportingCategoryPort reportingCategoryPort;

    public CalendarMonthQueryHandler(
            TransactionReadPort transactionReadPort,
            ReportingCategoryPort reportingCategoryPort) {
        this.transactionReadPort = transactionReadPort;
        this.reportingCategoryPort = reportingCategoryPort;
    }

    @Transactional(readOnly = true)
    public CalendarMonthResult handle(UUID userId, YearMonth month, UUID accountId, UUID categoryId, ReadTransactionType type) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        List<TransactionReadPort.ReadTransactionRow> txs = transactionReadPort.findForCalendar(
                userId,
                from,
                to,
                accountId,
                categoryId,
                type != null ? type.value() : null);

        Map<UUID, ReportingCategoryPort.CategoryView> categoriesById = reportingCategoryPort.listByUser(userId)
                .stream()
                .collect(Collectors.toMap(ReportingCategoryPort.CategoryView::id, category -> category));

        Map<LocalDate, List<TransactionReadPort.ReadTransactionRow>> byDay = txs.stream()
                .collect(Collectors.groupingBy(TransactionReadPort.ReadTransactionRow::txnDate));

        List<CalendarDayAggregateResult> days = byDay.entrySet().stream()
                .map(entry -> buildDay(entry.getKey(), entry.getValue(), categoriesById))
                .sorted((a, b) -> a.date().compareTo(b.date()))
                .toList();
        return new CalendarMonthResult(month.toString(), days);
    }

    private CalendarDayAggregateResult buildDay(
            LocalDate date,
            List<TransactionReadPort.ReadTransactionRow> rows,
            Map<UUID, ReportingCategoryPort.CategoryView> categoriesById) {
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        long transferCount = 0;
        long incomeCount = 0;
        long expenseCount = 0;
        Map<UUID, CategoryAccumulator> byCategory = new LinkedHashMap<>();
        for (TransactionReadPort.ReadTransactionRow tx : rows) {
            switch (ReadTransactionType.of(tx.type())) {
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
        List<TopCategoryResult> top = byCategory.values().stream()
                .sorted(Comparator
                        .comparing(CategoryAccumulator::amount, Comparator.reverseOrder())
                        .thenComparing(CategoryAccumulator::categoryId))
                .limit(TOP_CATEGORIES_LIMIT)
                .map(acc -> {
                    ReportingCategoryPort.CategoryView view = categoriesById.get(acc.categoryId);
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
