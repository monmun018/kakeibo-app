package com.example.kakeibo.contexts.categories.application.port;

import java.util.UUID;

public interface CategoryUsagePort {

    void purgeSoftDeletedEntries(UUID userId, UUID categoryId);

    boolean hasLedgerEntries(UUID userId, UUID categoryId);
}
