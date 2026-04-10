package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionReadAdapter implements TransactionReadPort {

    private final TransactionRepository transactionRepository;

    public PersistenceTransactionReadAdapter(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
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
        var resultPage = transactionRepository.searchByUserWithFilters(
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
        return transactionRepository.findVisibleByFilters(userId, fromDate, toDate, accountId, categoryId, type).stream()
                .map(this::toRow)
                .toList();
    }

    private ReadTransactionRow toRow(TransactionEntity entity) {
        return new ReadTransactionRow(
                entity.getId(),
                entity.getUser().getId(),
                entity.getAccount().getId(),
                entity.getToAccount() != null ? entity.getToAccount().getId() : null,
                entity.getCategory() != null ? entity.getCategory().getId() : null,
                entity.getType(),
                entity.getAmount(),
                Currency.of(entity.getCurrency()),
                entity.getTxnDate(),
                entity.getCounterpartyName(),
                entity.getNote(),
                entity.getPostingStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
