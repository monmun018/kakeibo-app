package com.example.kakeibo.contexts.categories.infrastructure.external;

import com.example.kakeibo.contexts.categories.application.port.CategoryUsagePort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
public class TransactionCategoryUsageAdapter implements CategoryUsagePort {

    private final TransactionRepository transactionRepository;

    public TransactionCategoryUsageAdapter(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Override
    public void purgeSoftDeletedTransactions(UUID userId, UUID categoryId) {
        // Canonical transactions keep soft-deleted rows for mutation idempotency and audit history.
    }

    @Override
    public boolean hasTransactions(UUID userId, UUID categoryId) {
        return transactionRepository.searchByUserWithFilters(
                        userId,
                        java.time.LocalDate.of(1970, 1, 1),
                        java.time.LocalDate.now().plusYears(100),
                        null,
                        categoryId,
                        null,
                        PageRequest.of(0, 1))
                .hasContent();
    }
}
