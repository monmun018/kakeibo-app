package com.example.kakeibo.contexts.categories.application.port;

import java.util.UUID;

public interface CategoryUsagePort {

    void purgeSoftDeletedTransactions(UUID userId, UUID categoryId);

    boolean hasTransactions(UUID userId, UUID categoryId);
}
