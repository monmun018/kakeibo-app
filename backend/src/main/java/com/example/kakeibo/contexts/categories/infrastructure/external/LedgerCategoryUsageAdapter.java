package com.example.kakeibo.contexts.categories.infrastructure.external;

import com.example.kakeibo.contexts.categories.application.port.CategoryUsagePort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class LedgerCategoryUsageAdapter implements CategoryUsagePort {

    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerCategoryUsageAdapter(LedgerEntryRepository ledgerEntryRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Override
    public void purgeSoftDeletedEntries(UUID userId, UUID categoryId) {
        ledgerEntryRepository.deleteSoftDeletedByUserIdAndCategoryId(userId, categoryId);
    }

    @Override
    public boolean hasLedgerEntries(UUID userId, UUID categoryId) {
        return ledgerEntryRepository.existsByUserIdAndCategoryId(userId, categoryId);
    }
}
