package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CalendarMonthQueryHandler {

    private final TransactionReadPort transactionReadPort;

    public CalendarMonthQueryHandler(TransactionReadPort transactionReadPort) {
        this.transactionReadPort = transactionReadPort;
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

        Map<LocalDate, List<TransactionReadPort.ReadTransactionRow>> byDay = txs.stream()
                .collect(Collectors.groupingBy(TransactionReadPort.ReadTransactionRow::txnDate));

        List<CalendarDayAggregateResult> days = byDay.entrySet().stream()
                .map(entry -> {
                    BigDecimal income = BigDecimal.ZERO;
                    BigDecimal expense = BigDecimal.ZERO;
                    long transferCount = 0;
                    for (TransactionReadPort.ReadTransactionRow tx : entry.getValue()) {
                        switch (ReadTransactionType.of(tx.type())) {
                            case INCOME -> income = income.add(tx.amount());
                            case EXPENSE -> expense = expense.add(tx.amount().abs());
                            default -> transferCount++;
                        }
                    }
                    return new CalendarDayAggregateResult(
                            entry.getKey(),
                            income,
                            expense,
                            income.subtract(expense),
                            transferCount,
                            entry.getValue().size());
                })
                .sorted((a, b) -> a.date().compareTo(b.date()))
                .toList();
        return new CalendarMonthResult(month.toString(), days);
    }
}
