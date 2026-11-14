package kakeibo.contexts.ledger.category.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JpaCategoryRepositoryTest {
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-08-01T00:00:00Z");
    private static final OffsetDateTime UPDATED_AT = OffsetDateTime.parse("2026-08-12T00:00:00Z");

    private final CategoryJpaRepository categories = mock(CategoryJpaRepository.class);
    private final JpaCategoryRepository repository = new JpaCategoryRepository(categories);

    @Test
    void saveCreatesCategoryWithResolvedParentRelationship() {
        UUID savedId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        CategoryEntity parent = entity(parentId, userId, "Living", null);
        Category category =
                new Category(
                        null,
                        userId,
                        "Food",
                        CategoryType.EXPENSE,
                        parentId,
                        2,
                        "utensils",
                        "#f97316",
                        CREATED_AT,
                        UPDATED_AT);
        when(categories.findById(parentId)).thenReturn(Optional.of(parent));
        when(categories.save(any(CategoryEntity.class)))
                .thenAnswer(
                        invocation -> {
                            CategoryEntity saved = invocation.getArgument(0);
                            saved.setId(savedId);
                            return saved;
                        });

        Category result = repository.save(category);

        ArgumentCaptor<CategoryEntity> captured = ArgumentCaptor.forClass(CategoryEntity.class);
        verify(categories).save(captured.capture());
        assertThat(captured.getValue().getParent()).isSameAs(parent);
        assertThat(captured.getValue().getName()).isEqualTo("Food");
        assertThat(captured.getValue().getType()).isEqualTo("expense");
        assertThat(result.id()).isEqualTo(savedId);
        assertThat(result.parentId()).isEqualTo(parentId);
    }

    @Test
    void findOwnedFiltersCategoryOwnedByAnotherUser() {
        UUID categoryId = UUID.randomUUID();
        CategoryEntity entity = entity(categoryId, UUID.randomUUID(), "Food", null);
        when(categories.findById(categoryId)).thenReturn(Optional.of(entity));

        assertThat(repository.findOwned(UUID.randomUUID(), categoryId)).isEmpty();
    }

    @Test
    void saveRejectsMissingParentUsingExistingErrorContract() {
        UUID parentId = UUID.randomUUID();
        Category category =
                new Category(
                        null,
                        UUID.randomUUID(),
                        "Food",
                        CategoryType.EXPENSE,
                        parentId,
                        1,
                        "dots",
                        "gray",
                        CREATED_AT,
                        UPDATED_AT);
        when(categories.findById(parentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> repository.save(category))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Parent category not found");
    }

    @Test
    void saveRejectsMissingExistingCategory() {
        UUID categoryId = UUID.randomUUID();
        Category category =
                new Category(
                        categoryId,
                        UUID.randomUUID(),
                        "Food",
                        CategoryType.EXPENSE,
                        null,
                        1,
                        "dots",
                        "gray",
                        CREATED_AT,
                        UPDATED_AT);
        when(categories.findById(categoryId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> repository.save(category))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Category not found");
    }

    private CategoryEntity entity(UUID id, UUID userId, String name, CategoryEntity parent) {
        CategoryEntity entity = new CategoryEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setName(name);
        entity.setType("expense");
        entity.setParent(parent);
        entity.setSortOrder(1);
        entity.setIcon("dots");
        entity.setColor("gray");
        entity.setCreatedAt(CREATED_AT);
        entity.setUpdatedAt(UPDATED_AT);
        return entity;
    }
}
