package kakeibo.contexts.ledger.budget.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.application.BudgetQueryService.GetBudgetsQuery;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BudgetQueryServiceTest {
    @Mock private BudgetRepository budgets;
    @Mock private TransactionQueryRepository transactions;
    @InjectMocks private BudgetQueryService queries;

    @Test
    void exposesGetBudgetsQueryEntryPoint() throws NoSuchMethodException {
        assertThat(BudgetQueryService.class.getDeclaredMethod("getBudgets", GetBudgetsQuery.class))
                .isNotNull();
    }

    @Test
    void getBudgetsCalculatesSpentRemainingAndPercentage() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        LocalDate month = LocalDate.of(2026, 8, 20);
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        Budget budget =
                new Budget(
                        UUID.randomUUID(),
                        userId,
                        categoryId,
                        "Food",
                        new BigDecimal("100"),
                        "MONTHLY",
                        LocalDate.of(2026, 8, 1),
                        LocalDate.of(2026, 8, 31),
                        now,
                        now);
        when(budgets.findByUserAndMonth(userId, LocalDate.of(2026, 8, 1))).thenReturn(List.of(budget));
        when(transactions.expenseTotalsByCategory(
                        userId, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31)))
                .thenReturn(Map.of(categoryId, new BigDecimal("25")));

        assertThat(queries.getBudgets(new GetBudgetsQuery(userId, month)))
                .singleElement()
                .satisfies(
                        result -> {
                            assertThat(result.spent()).isEqualByComparingTo("25");
                            assertThat(result.remaining()).isEqualByComparingTo("75");
                            assertThat(result.percentage()).isEqualTo(25.0);
                        });
    }
}
