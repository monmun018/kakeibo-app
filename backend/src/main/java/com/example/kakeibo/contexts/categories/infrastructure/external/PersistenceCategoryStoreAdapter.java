package com.example.kakeibo.contexts.categories.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.categories.application.port.CategoryStorePort;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceCategoryStoreAdapter implements CategoryStorePort {

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public PersistenceCategoryStoreAdapter(CategoryRepository categoryRepository, UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
    }

    @Override
    public CategoryRecord create(NewCategory category) {
        CategoryEntity entity = new CategoryEntity();
        entity.setUser(userRepository.findById(category.userId()).orElseThrow(() -> new NotFoundException("User not found")));
        apply(entity, category.name(), category.type(), category.parentId(), category.sortOrder(), category.icon(), category.color());
        entity.setCreatedAt(category.createdAt());
        entity.setUpdatedAt(category.updatedAt());
        return toRecord(categoryRepository.save(entity));
    }

    @Override
    public List<CategoryRecord> listByUser(UUID userId) {
        return categoryRepository.findByUserIdOrderBySortOrderAscNameAsc(userId).stream()
                .map(this::toRecord)
                .toList();
    }

    @Override
    public Optional<CategoryRecord> findOwned(UUID userId, UUID categoryId) {
        return categoryRepository.findById(categoryId)
                .filter(category -> category.getUser().getId().equals(userId))
                .map(this::toRecord);
    }

    @Override
    public CategoryRecord save(CategoryRecord category) {
        CategoryEntity entity = categoryRepository.findById(category.id())
                .orElseThrow(() -> new NotFoundException("Category not found"));
        apply(entity, category.name(), category.type(), category.parentId(), category.sortOrder(), category.icon(), category.color());
        entity.setUpdatedAt(category.updatedAt());
        return toRecord(categoryRepository.save(entity));
    }

    @Override
    public void delete(UUID userId, UUID categoryId) {
        CategoryEntity entity = categoryRepository.findById(categoryId)
                .filter(category -> category.getUser().getId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Category not found"));
        categoryRepository.delete(entity);
    }

    private void apply(
            CategoryEntity entity,
            String name,
            com.example.kakeibo.sharedkernel.domain.CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color) {
        entity.setName(name);
        entity.setType(type.value());
        entity.setParent(parentId != null
                ? categoryRepository.findById(parentId).orElseThrow(() -> new NotFoundException("Parent category not found"))
                : null);
        entity.setSortOrder(sortOrder);
        entity.setIcon(icon);
        entity.setColor(color);
    }

    private CategoryRecord toRecord(CategoryEntity entity) {
        return new CategoryRecord(
                entity.getId(),
                entity.getUser().getId(),
                entity.getName(),
                com.example.kakeibo.sharedkernel.domain.CategoryType.of(entity.getType()),
                entity.getParent() != null ? entity.getParent().getId() : null,
                entity.getSortOrder(),
                entity.getIcon(),
                entity.getColor(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
