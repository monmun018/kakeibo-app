package kakeibo.contexts.ledger.budget.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.application.BudgetCommandService.SetBudgetCommand;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class BudgetCommandServiceTest {
    private final BudgetRepository budgets = Mockito.mock(BudgetRepository.class);
    private final CategoryRepository categories = Mockito.mock(CategoryRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-08-12T00:00:00Z"), ZoneOffset.UTC);
    private final BudgetCommandService commands =
            new BudgetCommandService(budgets, categories, clock);

    @Test
    void setBudgetCreatesMonthlyBudgetFromOwnedCategory() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        Category category =
                new Category(
                        categoryId, userId, "Food", CategoryType.EXPENSE, null, 1, "dots", "#9ca3af", now, now);
        when(categories.findOwned(userId, categoryId)).thenReturn(Optional.of(category));
        when(budgets.find(userId, categoryId, LocalDate.of(2026, 8, 1))).thenReturn(Optional.empty());
        when(budgets.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        commands.setBudget(
                new SetBudgetCommand(
                        userId, categoryId, new BigDecimal("50000"), LocalDate.of(2026, 8, 20)));

        verify(budgets)
                .save(
                        Budget.monthly(
                                userId,
                                categoryId,
                                "Food",
                                new BigDecimal("50000"),
                                LocalDate.of(2026, 8, 1),
                                now));
    }

    @Test
    void setBudgetChangesExistingAmountWithoutReplacingIdentity() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID budgetId = UUID.randomUUID();
        OffsetDateTime created = OffsetDateTime.parse("2026-07-01T00:00:00Z");
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        Category category =
                new Category(
                        categoryId, userId, "Food", CategoryType.EXPENSE, null, 1, "dots", "gray", now, now);
        Budget current =
                new Budget(
                        budgetId,
                        userId,
                        categoryId,
                        "Food",
                        BigDecimal.TEN,
                        "MONTHLY",
                        LocalDate.of(2026, 8, 1),
                        LocalDate.of(2026, 8, 31),
                        created,
                        created);
        when(categories.findOwned(userId, categoryId)).thenReturn(Optional.of(category));
        when(budgets.find(userId, categoryId, LocalDate.of(2026, 8, 1)))
                .thenReturn(Optional.of(current));

        commands.setBudget(
                new SetBudgetCommand(userId, categoryId, BigDecimal.TEN, LocalDate.of(2026, 8, 20)));

        verify(budgets).save(current.changeAmount(BigDecimal.TEN, now));
    }

    @Test
    void setBudgetDeletesWhenAmountIsZero() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        Category category =
                new Category(
                        categoryId, userId, "Food", CategoryType.EXPENSE, null, 1, "dots", "gray", now, now);
        when(categories.findOwned(userId, categoryId)).thenReturn(Optional.of(category));

        commands.setBudget(
                new SetBudgetCommand(userId, categoryId, BigDecimal.ZERO, LocalDate.of(2026, 8, 20)));

        verify(budgets).delete(userId, categoryId, LocalDate.of(2026, 8, 1));
    }
}
