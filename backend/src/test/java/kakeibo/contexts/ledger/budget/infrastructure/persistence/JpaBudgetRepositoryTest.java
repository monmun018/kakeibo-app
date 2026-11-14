package kakeibo.contexts.ledger.budget.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JpaBudgetRepositoryTest {
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-12T00:00:00Z");

    private final BudgetJpaRepository budgets = mock(BudgetJpaRepository.class);
    private final CategoryJpaRepository categories = mock(CategoryJpaRepository.class);
    private final JpaBudgetRepository repository = new JpaBudgetRepository(budgets, categories);

    @Test
    void saveCreatesBudgetWithResolvedCategoryRelationship() {
        UUID budgetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        CategoryEntity category = category(categoryId, userId, "Food");
        Budget budget =
                Budget.monthly(
                        userId, categoryId, "Food", new BigDecimal("50000"), LocalDate.of(2026, 8, 1), NOW);
        when(categories.findById(categoryId)).thenReturn(Optional.of(category));
        when(budgets.save(any(BudgetEntity.class)))
                .thenAnswer(
                        invocation -> {
                            BudgetEntity saved = invocation.getArgument(0);
                            saved.setId(budgetId);
                            return saved;
                        });

        Budget result = repository.save(budget);

        ArgumentCaptor<BudgetEntity> captured = ArgumentCaptor.forClass(BudgetEntity.class);
        verify(budgets).save(captured.capture());
        assertThat(captured.getValue().getCategory()).isSameAs(category);
        assertThat(captured.getValue().getAmount()).isEqualByComparingTo("50000");
        assertThat(result.id()).isEqualTo(budgetId);
        assertThat(result.categoryName()).isEqualTo("Food");
    }

    @Test
    void findByUserAndMonthMapsCategoryRelationshipIntoDomainBudget() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID budgetId = UUID.randomUUID();
        LocalDate month = LocalDate.of(2026, 8, 1);
        BudgetEntity entity = entity(budgetId, userId, category(categoryId, userId, "Food"), month);
        when(budgets.findByUserIdAndStartDate(userId, month)).thenReturn(List.of(entity));

        assertThat(repository.findByUserAndMonth(userId, month))
                .singleElement()
                .satisfies(
                        result -> {
                            assertThat(result.id()).isEqualTo(budgetId);
                            assertThat(result.categoryId()).isEqualTo(categoryId);
                            assertThat(result.categoryName()).isEqualTo("Food");
                        });
    }

    @Test
    void saveRejectsMissingCategoryUsingExistingErrorContract() {
        UUID categoryId = UUID.randomUUID();
        Budget budget =
                Budget.monthly(
                        UUID.randomUUID(), categoryId, "Food", BigDecimal.TEN, LocalDate.of(2026, 8, 1), NOW);
        when(categories.findById(categoryId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> repository.save(budget))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Category not found");
    }

    private CategoryEntity category(UUID id, UUID userId, String name) {
        CategoryEntity entity = new CategoryEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setName(name);
        entity.setType("expense");
        entity.setCreatedAt(NOW);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private BudgetEntity entity(UUID id, UUID userId, CategoryEntity category, LocalDate monthStart) {
        BudgetEntity entity = new BudgetEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setCategory(category);
        entity.setAmount(new BigDecimal("50000"));
        entity.setPeriod("MONTHLY");
        entity.setStartDate(monthStart);
        entity.setEndDate(monthStart.withDayOfMonth(monthStart.lengthOfMonth()));
        entity.setCreatedAt(NOW);
        entity.setUpdatedAt(NOW);
        return entity;
    }
}
