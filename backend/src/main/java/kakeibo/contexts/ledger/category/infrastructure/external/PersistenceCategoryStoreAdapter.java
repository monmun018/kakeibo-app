package kakeibo.contexts.ledger.category.infrastructure.external;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.port.CategoryStorePort;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

@Component
public class PersistenceCategoryStoreAdapter implements CategoryStorePort {

  private final CategoryRepository categoryRepository;

  public PersistenceCategoryStoreAdapter(CategoryRepository categoryRepository) {
    this.categoryRepository = categoryRepository;
  }

  @Override
  public CategoryRecord create(NewCategory category) {
    CategoryEntity entity = new CategoryEntity();
    entity.setUserId(category.userId());
    apply(
        entity,
        category.name(),
        category.type(),
        category.parentId(),
        category.sortOrder(),
        category.icon(),
        category.color());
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
    return categoryRepository
        .findById(categoryId)
        .filter(category -> category.getUserId().equals(userId))
        .map(this::toRecord);
  }

  @Override
  public CategoryRecord save(CategoryRecord category) {
    CategoryEntity entity =
        categoryRepository
            .findById(category.id())
            .orElseThrow(() -> new NotFoundException("Category not found"));
    apply(
        entity,
        category.name(),
        category.type(),
        category.parentId(),
        category.sortOrder(),
        category.icon(),
        category.color());
    entity.setUpdatedAt(category.updatedAt());
    return toRecord(categoryRepository.save(entity));
  }

  @Override
  public void delete(UUID userId, UUID categoryId) {
    CategoryEntity entity =
        categoryRepository
            .findById(categoryId)
            .filter(category -> category.getUserId().equals(userId))
            .orElseThrow(() -> new NotFoundException("Category not found"));
    categoryRepository.delete(entity);
  }

  private void apply(
      CategoryEntity entity,
      String name,
      kakeibo.sharedkernel.domain.CategoryType type,
      UUID parentId,
      Integer sortOrder,
      String icon,
      String color) {
    entity.setName(name);
    entity.setType(type.value());
    entity.setParent(
        parentId != null
            ? categoryRepository
                .findById(parentId)
                .orElseThrow(() -> new NotFoundException("Parent category not found"))
            : null);
    entity.setSortOrder(sortOrder);
    entity.setIcon(icon);
    entity.setColor(color);
  }

  private CategoryRecord toRecord(CategoryEntity entity) {
    return new CategoryRecord(
        entity.getId(),
        entity.getUserId(),
        entity.getName(),
        kakeibo.sharedkernel.domain.CategoryType.of(entity.getType()),
        entity.getParent() != null ? entity.getParent().getId() : null,
        entity.getSortOrder(),
        entity.getIcon(),
        entity.getColor(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }
}
