package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ListTransactionsQueryHandler {

    private final TransactionReadPort transactionReadPort;

    public ListTransactionsQueryHandler(TransactionReadPort transactionReadPort) {
        this.transactionReadPort = transactionReadPort;
    }

    @Transactional(readOnly = true)
    public PageResult<TransactionReadItem> handle(
            UUID userId,
            LocalDate from,
            LocalDate to,
            UUID accountId,
            UUID categoryId,
            ReadTransactionType type,
            int page,
            int size) {
        LocalDate fromDate = from != null ? from : LocalDate.of(1970, 1, 1);
        LocalDate toDate = to != null ? to : LocalDate.now().plusYears(100);
        TransactionReadPort.ReadPage resultPage = transactionReadPort.search(
                userId,
                fromDate,
                toDate,
                accountId,
                categoryId,
                type != null ? type.value() : null,
                page,
                size);

        List<TransactionReadItem> items = resultPage.items().stream()
                .map(this::toReadItem)
                .toList();
        return new PageResult<>(items, resultPage.page(), resultPage.size(), resultPage.total());
    }

    private TransactionReadItem toReadItem(TransactionReadPort.ReadTransactionRow entity) {
        return new TransactionReadItem(
                entity.transactionId(),
                ReadTransactionType.of(entity.type()),
                entity.amount(),
                entity.currency(),
                entity.txnDate(),
                entity.accountId(),
                entity.toAccountId(),
                entity.categoryId(),
                entity.counterpartyName(),
                entity.note(),
                entity.postingStatus());
    }
}
