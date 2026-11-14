package kakeibo.contexts.ledger.category.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Implements category aggregate persistence with JPA. */
@Repository
public class JpaCategoryRepository implements CategoryRepository {
    private final CategoryJpaRepository categories;

    /** Creates the JPA-backed category repository. */
    public JpaCategoryRepository(CategoryJpaRepository categories) {
        this.categories = categories;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Category> findOwned(UUID userId, UUID categoryId) {
        return categories
                .findById(categoryId)
                .filter(category -> category.getUserId().equals(userId))
                .map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Category> findByUserId(UUID userId) {
        return categories.findByUserIdOrderBySortOrderAscNameAsc(userId).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public Category save(Category category) {
        CategoryEntity entity =
                category.id() == null
                        ? new CategoryEntity()
                        : categories
                                .findById(category.id())
                                .orElseThrow(() -> new NotFoundException("Category not found"));
        entity.setUserId(category.userId());
        entity.setName(category.name());
        entity.setType(category.type().value());
        entity.setParent(requireParent(category.parentId()));
        entity.setSortOrder(category.sortOrder());
        entity.setIcon(category.icon());
        entity.setColor(category.color());
        entity.setCreatedAt(category.createdAt());
        entity.setUpdatedAt(category.updatedAt());
        return toDomain(categories.save(entity));
    }

    @Override
    @Transactional
    public void deleteOwned(UUID userId, UUID categoryId) {
        CategoryEntity entity =
                categories
                        .findById(categoryId)
                        .filter(category -> category.getUserId().equals(userId))
                        .orElseThrow(() -> new NotFoundException("Category not found"));
        categories.delete(entity);
    }

    /** Resolves an optional parent relationship while preserving the parent-not-found contract. */
    private CategoryEntity requireParent(UUID parentId) {
        return parentId != null
                ? categories
                        .findById(parentId)
                        .orElseThrow(() -> new NotFoundException("Parent category not found"))
                : null;
    }

    /**
     * Maps category persistence state, including an optional parent relationship, to the aggregate.
     */
    private Category toDomain(CategoryEntity entity) {
        return new Category(
                entity.getId(),
                entity.getUserId(),
                entity.getName(),
                CategoryType.of(entity.getType()),
                entity.getParent() != null ? entity.getParent().getId() : null,
                entity.getSortOrder(),
                entity.getIcon(),
                entity.getColor(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
