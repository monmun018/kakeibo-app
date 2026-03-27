package com.example.kakeibo.contexts.categories.application.port;

import com.example.kakeibo.sharedkernel.domain.CategoryType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryStorePort {

    CategoryRecord create(NewCategory category);

    List<CategoryRecord> listByUser(UUID userId);

    Optional<CategoryRecord> findOwned(UUID userId, UUID categoryId);

    CategoryRecord save(CategoryRecord category);

    void delete(UUID userId, UUID categoryId);

    record NewCategory(
            UUID userId,
            String name,
            CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    record CategoryRecord(
            UUID id,
            UUID userId,
            String name,
            CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
