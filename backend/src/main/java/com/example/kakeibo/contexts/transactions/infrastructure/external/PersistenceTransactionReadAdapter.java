package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelRepository;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionReadAdapter implements TransactionReadPort {

    private final TransactionReadModelRepository transactionReadModelRepository;

    public PersistenceTransactionReadAdapter(TransactionReadModelRepository transactionReadModelRepository) {
        this.transactionReadModelRepository = transactionReadModelRepository;
    }

    @Override
    public ReadPage search(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            String type,
            int page,
            int size) {
        var resultPage = transactionReadModelRepository.search(
                userId,
                fromDate,
                toDate,
                accountId,
                categoryId,
                type,
                PageRequest.of(Math.max(page, 0), Math.max(size, 1), Sort.by(Sort.Direction.DESC, "txnDate")
                        .and(Sort.by(Sort.Direction.DESC, "createdAt"))));
        return new ReadPage(
                resultPage.getContent().stream().map(this::toRow).toList(),
                resultPage.getNumber(),
                resultPage.getSize(),
                resultPage.getTotalElements());
    }

    @Override
    public List<ReadTransactionRow> findForCalendar(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            String type) {
        return transactionReadModelRepository.findForCalendar(userId, fromDate, toDate, accountId, categoryId, type).stream()
                .map(this::toRow)
                .toList();
    }

    private ReadTransactionRow toRow(TransactionReadModelEntity entity) {
        return new ReadTransactionRow(
                entity.getEntryId(),
                entity.getUserId(),
                entity.getAccountId(),
                entity.getCategoryId(),
                entity.getType(),
                entity.getAmount(),
                Currency.of(entity.getCurrency()),
                entity.getTxnDate(),
                entity.getNote(),
                entity.getTransferGroupId(),
                entity.getCreatedAt());
    }
}
