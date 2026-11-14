package kakeibo.contexts.ledger.category.domain;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.CategoryType;

/** Represents a user-owned Ledger category and its hierarchy and display metadata. */
public record Category(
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

    /** Enforces the identity and classification required for every persisted category. */
    public Category {
        if (userId == null) {
            throw new IllegalArgumentException("category user is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("category name is required");
        }
        if (type == null) {
            throw new IllegalArgumentException("category type is required");
        }
    }

    /** Returns this category with mutable details changed and identity preserved. */
    public Category changeDetails(
            String nextName,
            CategoryType nextType,
            UUID nextParentId,
            Integer nextSortOrder,
            String nextIcon,
            String nextColor,
            OffsetDateTime nextUpdatedAt) {
        return new Category(
                id,
                userId,
                nextName,
                nextType,
                nextParentId,
                nextSortOrder,
                nextIcon,
                nextColor,
                createdAt,
                nextUpdatedAt);
    }
}
