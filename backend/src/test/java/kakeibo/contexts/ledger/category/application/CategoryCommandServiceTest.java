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
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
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
import org.springframework.context.ApplicationEventPublisher;

class CategoryCommandServiceTest {
    private final CategoryRepository categories = Mockito.mock(CategoryRepository.class);
    private final TransactionCategoryUsage usage = Mockito.mock(TransactionCategoryUsage.class);
    private final ApplicationEventPublisher applicationEvents =
            Mockito.mock(ApplicationEventPublisher.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-08-12T00:00:00Z"), ZoneOffset.UTC);
    private final CategoryCommandService commands =
            new CategoryCommandService(categories, usage, applicationEvents, clock);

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

    @Test
    void updatePublishesCategoryReportRebuildEventWhenNameOrTypeChangesAndActiveMonthsExist() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Category existing = category(categoryId, userId, "Food");
        when(categories.findOwned(userId, categoryId)).thenReturn(Optional.of(existing));
        when(categories.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));
        Set<YearMonth> months =
                Set.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8));
        when(usage.findActiveTransactionMonthsForCategory(userId, categoryId)).thenReturn(months);

        commands.update(
                new CategoryCommandService.UpdateCategoryCommand(
                        userId, categoryId, "Dining", null, null, null, null, null));

        verify(applicationEvents)
                .publishEvent(new CategoryReportRebuildEvent(userId, categoryId, months));
    }

    @Test
    void updateDoesNotPublishRebuildEventWhenOnlyColorOrIconChanges() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Category existing = category(categoryId, userId, "Food");
        when(categories.findOwned(userId, categoryId)).thenReturn(Optional.of(existing));
        when(categories.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        commands.update(
                new CategoryCommandService.UpdateCategoryCommand(
                        userId, categoryId, "Food", CategoryType.EXPENSE, null, 2, "utensils", "#ef4444"));

        verify(usage, never()).findActiveTransactionMonthsForCategory(any(), any());
        verify(applicationEvents, never()).publishEvent(any());
    }

    private Category category(UUID id, UUID userId, String name) {
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        return new Category(
                id, userId, name, CategoryType.EXPENSE, null, 1, "dots", "#9ca3af", now, now);
    }
}
