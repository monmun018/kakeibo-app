package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CalendarDayQueryHandler {

    private final TransactionReadPort transactionReadPort;
    private final TransactionAccountPort transactionAccountPort;
    private final TransactionCategoryPort transactionCategoryPort;

    public CalendarDayQueryHandler(
            TransactionReadPort transactionReadPort,
            TransactionAccountPort transactionAccountPort,
            TransactionCategoryPort transactionCategoryPort) {
        this.transactionReadPort = transactionReadPort;
        this.transactionAccountPort = transactionAccountPort;
        this.transactionCategoryPort = transactionCategoryPort;
    }

    @Transactional(readOnly = true)
    public CalendarDayResult handle(UUID userId, LocalDate date, UUID accountId, UUID categoryId, ReadTransactionType type) {
        List<TransactionReadPort.ReadTransactionRow> txs = transactionReadPort.findForCalendar(
                userId,
                date,
                date,
                accountId,
                categoryId,
                type != null ? type.value() : null);

        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        long transferCount = 0;
        for (TransactionReadPort.ReadTransactionRow tx : txs) {
            switch (ReadTransactionType.of(tx.type())) {
                case INCOME -> income = income.add(tx.amount());
                case EXPENSE -> expense = expense.add(tx.amount().abs());
                default -> transferCount++;
            }
        }

        Map<UUID, String> accountNames = transactionAccountPort.namesByUser(userId);
        Map<UUID, String> categoryNames = transactionCategoryPort.namesByUser(userId);

        List<CalendarDayTransactionResult> items = txs.stream()
                .sorted(Comparator.comparing(TransactionReadPort.ReadTransactionRow::createdAt).reversed())
                .map(tx -> new CalendarDayTransactionResult(
                        tx.transactionId(),
                        ReadTransactionType.of(tx.type()),
                        tx.accountId(),
                        accountNames.getOrDefault(tx.accountId(), tx.accountId().toString()),
                        tx.toAccountId(),
                        tx.toAccountId() != null
                                ? accountNames.getOrDefault(tx.toAccountId(), tx.toAccountId().toString())
                                : null,
                        tx.categoryId(),
                        tx.categoryId() != null ? categoryNames.getOrDefault(tx.categoryId(), tx.categoryId().toString()) : null,
                        tx.amount(),
                        tx.currency(),
                        tx.txnDate(),
                        tx.note(),
                        tx.postingStatus()))
                .toList();

        return new CalendarDayResult(
                date,
                income,
                expense,
                income.subtract(expense),
                transferCount,
                items);
    }
}
