package com.example.kakeibo.contexts.transactions.application.port;

import com.example.kakeibo.sharedkernel.domain.CategoryType;
import java.util.Map;
import java.util.UUID;

public interface TransactionCategoryPort {

    OwnedCategory requireOwned(UUID userId, UUID categoryId);

    Map<UUID, String> namesByUser(UUID userId);

    record OwnedCategory(UUID id, CategoryType type) {
    }
}
