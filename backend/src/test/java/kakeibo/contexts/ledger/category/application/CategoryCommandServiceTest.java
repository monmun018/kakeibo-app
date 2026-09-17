package kakeibo.contexts.ledger.category.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryCommandService.CreateCategoryCommand;
import kakeibo.contexts.ledger.category.application.CategoryCommandService.DeleteCategoryCommand;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionCategoryUsage;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class CategoryCommandServiceTest {
  private final CategoryRepository categories = Mockito.mock(CategoryRepository.class);
  private final TransactionCategoryUsage usage = Mockito.mock(TransactionCategoryUsage.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-08-12T00:00:00Z"), ZoneOffset.UTC);
  private final CategoryCommandService commands =
      new CategoryCommandService(categories, usage, clock);

  @Test
  void createUsesDefaultsAndReturnsSavedCategory() {
    UUID userId = UUID.randomUUID();
    Category saved = category(UUID.randomUUID(), userId, "Food");
    when(categories.save(any(Category.class))).thenReturn(saved);

    var result =
        commands.create(
            new CreateCategoryCommand(userId, "Food", CategoryType.EXPENSE, null, 1, null, null));

    assertThat(result.id()).isEqualTo(saved.id());
    verify(categories)
        .save(
            new Category(
                null,
                userId,
                "Food",
                CategoryType.EXPENSE,
                null,
                1,
                "dots",
                "#9ca3af",
                OffsetDateTime.parse("2026-08-12T00:00:00Z"),
                OffsetDateTime.parse("2026-08-12T00:00:00Z")));
  }

  @Test
  void createRejectsParentOwnedByAnotherUser() {
    UUID userId = UUID.randomUUID();
    UUID parentId = UUID.randomUUID();
    when(categories.findOwned(userId, parentId)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                commands.create(
                    new CreateCategoryCommand(
                        userId, "Food", CategoryType.EXPENSE, parentId, 1, null, null)))
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Parent category not found");
    verify(categories, never()).save(any());
  }

  @Test
  void deleteRejectsCategoryStillUsedByTransactions() {
    UUID userId = UUID.randomUUID();
    UUID categoryId = UUID.randomUUID();
    when(categories.findOwned(userId, categoryId))
        .thenReturn(Optional.of(category(categoryId, userId, "Food")));
    when(usage.hasActiveTransactionsForCategory(userId, categoryId)).thenReturn(true);

    assertThatThrownBy(() -> commands.delete(new DeleteCategoryCommand(userId, categoryId)))
        .isInstanceOf(CategoryHasTransactionsException.class)
        .hasMessage("Category has existing transactions");
    verify(categories, never()).deleteOwned(userId, categoryId);
  }

  @Test
  void deleteSuccessfullyDeletesUnusedCategory() {
    UUID userId = UUID.randomUUID();
    UUID categoryId = UUID.randomUUID();
    when(categories.findOwned(userId, categoryId))
        .thenReturn(Optional.of(category(categoryId, userId, "Food")));
    when(usage.hasActiveTransactionsForCategory(userId, categoryId)).thenReturn(false);

    commands.delete(new DeleteCategoryCommand(userId, categoryId));

    verify(usage).purgeSoftDeletedForCategory(userId, categoryId);
    verify(usage).hasActiveTransactionsForCategory(userId, categoryId);
    verify(categories).deleteOwned(userId, categoryId);
  }

  private Category category(UUID id, UUID userId, String name) {
    OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
    return new Category(
        id, userId, name, CategoryType.EXPENSE, null, 1, "dots", "#9ca3af", now, now);
  }
}
