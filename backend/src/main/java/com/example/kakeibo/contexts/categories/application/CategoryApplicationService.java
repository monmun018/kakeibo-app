package com.example.kakeibo.contexts.categories.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.contexts.categories.application.port.CategoryStorePort;
import com.example.kakeibo.contexts.categories.application.port.CategoryStorePort.CategoryRecord;
import com.example.kakeibo.contexts.categories.application.port.CategoryStorePort.NewCategory;
import com.example.kakeibo.contexts.categories.application.port.CategoryUsagePort;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryApplicationService {
    private static final String DEFAULT_ICON = "dots";
    private static final String DEFAULT_COLOR = "#9ca3af";

    private final CategoryStorePort categoryStorePort;
    private final CategoryUsagePort categoryUsagePort;

    public CategoryApplicationService(
            CategoryStorePort categoryStorePort,
            CategoryUsagePort categoryUsagePort) {
        this.categoryStorePort = categoryStorePort;
        this.categoryUsagePort = categoryUsagePort;
    }

    @Transactional
    public CategoryResult create(CreateCategoryCommand command) {
        if (command.parentId() != null) {
            categoryStorePort.findOwned(command.userId(), command.parentId())
                    .orElseThrow(() -> new NotFoundException("Parent category not found"));
        }
        OffsetDateTime now = OffsetDateTime.now();
        CategoryRecord saved = categoryStorePort.create(new NewCategory(
                command.userId(),
                command.name(),
                command.type(),
                command.parentId(),
                command.sortOrder(),
                command.icon() != null ? command.icon() : DEFAULT_ICON,
                command.color() != null ? command.color() : DEFAULT_COLOR,
                now,
                now));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<CategoryResult> listByUser(ListCategoriesQuery query) {
        return categoryStorePort.listByUser(query.userId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CategoryResult update(UpdateCategoryCommand command) {
        CategoryRecord entity = categoryStorePort.findOwned(command.userId(), command.categoryId())
                .orElseThrow(() -> new NotFoundException("Category not found"));
        UUID parentId = entity.parentId();
        if (command.parentId() != null) {
            categoryStorePort.findOwned(command.userId(), command.parentId())
                    .orElseThrow(() -> new NotFoundException("Parent category not found"));
            parentId = command.parentId();
        }
        CategoryRecord updated = categoryStorePort.save(new CategoryRecord(
                entity.id(),
                entity.userId(),
                command.name() != null ? command.name() : entity.name(),
                command.type() != null ? command.type() : entity.type(),
                parentId,
                command.sortOrder() != null ? command.sortOrder() : entity.sortOrder(),
                command.icon() != null ? command.icon() : entity.icon(),
                command.color() != null ? command.color() : entity.color(),
                entity.createdAt(),
                OffsetDateTime.now()));
        return toResponse(updated);
    }

    @Transactional
    public void delete(DeleteCategoryCommand command) {
        categoryStorePort.findOwned(command.userId(), command.categoryId())
                .orElseThrow(() -> new NotFoundException("Category not found"));
        categoryUsagePort.purgeSoftDeletedTransactions(command.userId(), command.categoryId());
        if (categoryUsagePort.hasTransactions(command.userId(), command.categoryId())) {
            throw new IllegalArgumentException("Cannot delete category with existing transactions");
        }
        categoryStorePort.delete(command.userId(), command.categoryId());
    }

    private CategoryResult toResponse(CategoryRecord entity) {
        return new CategoryResult(
                entity.id(),
                entity.userId(),
                entity.name(),
                entity.type(),
                entity.parentId(),
                entity.sortOrder(),
                entity.icon() != null ? entity.icon() : DEFAULT_ICON,
                entity.color() != null ? entity.color() : DEFAULT_COLOR);
    }

    public record CreateCategoryCommand(
            UUID userId,
            String name,
            CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color) {
    }

    public record ListCategoriesQuery(UUID userId) {
    }

    public record UpdateCategoryCommand(
            UUID userId,
            UUID categoryId,
            String name,
            CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color) {
    }

    public record DeleteCategoryCommand(UUID userId, UUID categoryId) {
    }

    public record CategoryResult(
            UUID id,
            UUID userId,
            String name,
            CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color) {
    }
}
