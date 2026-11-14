package kakeibo.contexts.ledger.budget.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.platform.id.UuidGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BudgetThresholdEvaluatorTest {
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID BUDGET_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final UUID EVENT_ID_1 = UUID.fromString("00000000-0000-7000-8000-000000000011");
    private static final UUID EVENT_ID_2 = UUID.fromString("00000000-0000-7000-8000-000000000012");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-15T10:00:00Z");

    private BudgetRepository budgets;
    private TransactionQueryRepository transactions;
    private BudgetThresholdEvents events;
    private UuidGenerator ids;
    private BudgetThresholdEvaluator evaluator;

    @BeforeEach
    void setUp() {
        budgets = mock(BudgetRepository.class);
        transactions = mock(TransactionQueryRepository.class);
        events = mock(BudgetThresholdEvents.class);
        ids = mock(UuidGenerator.class);
        when(ids.generate()).thenReturn(EVENT_ID_1, EVENT_ID_2);
        evaluator = new BudgetThresholdEvaluator(budgets, transactions, events, ids);
    }

    @Test
    void jumpFromSeventyToOneHundredTenEmitsBothOwnedThresholdFacts() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);
        Budget budget = budgetOf(new BigDecimal("1000"));
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.of(budget));
        when(transactions.expenseTotalsByCategory(USER_ID, start, end))
                .thenReturn(Map.of(CATEGORY_ID, new BigDecimal("1100")));

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        ArgumentCaptor<BudgetThresholdReachedV1> captor =
                ArgumentCaptor.forClass(BudgetThresholdReachedV1.class);
        verify(events, times(2)).append(captor.capture());
        List<BudgetThresholdReachedV1> captured = captor.getAllValues();

        assertThat(captured.get(0))
                .satisfies(
                        event -> {
                            assertThat(event.eventId()).isEqualTo(EVENT_ID_1);
                            assertThat(event.userId()).isEqualTo(USER_ID);
                            assertThat(event.budgetId()).isEqualTo(BUDGET_ID);
                            assertThat(event.month()).isEqualTo("2026-08");
                            assertThat(event.threshold()).isEqualTo(80);
                            assertThat(event.occurredAt()).isEqualTo(NOW);
                        });

        assertThat(captured.get(1))
                .satisfies(
                        event -> {
                            assertThat(event.eventId()).isEqualTo(EVENT_ID_2);
                            assertThat(event.userId()).isEqualTo(USER_ID);
                            assertThat(event.budgetId()).isEqualTo(BUDGET_ID);
                            assertThat(event.month()).isEqualTo("2026-08");
                            assertThat(event.threshold()).isEqualTo(100);
                            assertThat(event.occurredAt()).isEqualTo(NOW);
                        });
    }

    @Test
    void exactlyEightyEmitsThresholdEightyOnly() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);
        Budget budget = budgetOf(new BigDecimal("1000"));
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.of(budget));
        when(transactions.expenseTotalsByCategory(USER_ID, start, end))
                .thenReturn(Map.of(CATEGORY_ID, new BigDecimal("800")));

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        ArgumentCaptor<BudgetThresholdReachedV1> captor =
                ArgumentCaptor.forClass(BudgetThresholdReachedV1.class);
        verify(events, times(1)).append(captor.capture());
        assertThat(captor.getValue())
                .satisfies(
                        event -> {
                            assertThat(event.eventId()).isEqualTo(EVENT_ID_1);
                            assertThat(event.userId()).isEqualTo(USER_ID);
                            assertThat(event.budgetId()).isEqualTo(BUDGET_ID);
                            assertThat(event.month()).isEqualTo("2026-08");
                            assertThat(event.threshold()).isEqualTo(80);
                            assertThat(event.occurredAt()).isEqualTo(NOW);
                        });
    }

    @Test
    void exactlyOneHundredEmitsBothThresholdEightyAndOneHundred() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);
        Budget budget = budgetOf(new BigDecimal("1000"));
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.of(budget));
        when(transactions.expenseTotalsByCategory(USER_ID, start, end))
                .thenReturn(Map.of(CATEGORY_ID, new BigDecimal("1000")));

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        ArgumentCaptor<BudgetThresholdReachedV1> captor =
                ArgumentCaptor.forClass(BudgetThresholdReachedV1.class);
        verify(events, times(2)).append(captor.capture());
        assertThat(captor.getAllValues().get(0).threshold()).isEqualTo(80);
        assertThat(captor.getAllValues().get(1).threshold()).isEqualTo(100);
    }

    @Test
    void belowEightyPercentEmitsNoEvents() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);
        Budget budget = budgetOf(new BigDecimal("10000"));
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.of(budget));
        when(transactions.expenseTotalsByCategory(USER_ID, start, end))
                .thenReturn(Map.of(CATEGORY_ID, new BigDecimal("7999")));

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        verify(events, never()).append(any());
    }

    @Test
    void missingBudgetEmitsNoEvents() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.empty());

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        verify(events, never()).append(any());
        verify(transactions, never()).expenseTotalsByCategory(any(), any(), any());
    }

    @Test
    void zeroBudgetAmountEmitsNoEvents() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        Budget budget = budgetOf(BigDecimal.ZERO);
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.of(budget));

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        verify(events, never()).append(any());
    }

    @Test
    void repeatedEvaluatorRunsReEmitFactsWithoutOwningDeduplication() {
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);
        Budget budget = budgetOf(new BigDecimal("1000"));
        when(budgets.find(USER_ID, CATEGORY_ID, start)).thenReturn(Optional.of(budget));
        when(transactions.expenseTotalsByCategory(USER_ID, start, end))
                .thenReturn(Map.of(CATEGORY_ID, new BigDecimal("1200")));

        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);
        evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

        verify(events, times(4)).append(any(BudgetThresholdReachedV1.class));
    }

    private static Budget budgetOf(BigDecimal amount) {
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);
        return new Budget(
                BUDGET_ID, USER_ID, CATEGORY_ID, "Food", amount, "MONTHLY", start, end, NOW, NOW);
    }
}
