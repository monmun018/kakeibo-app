package kakeibo.contexts.ledger.budget.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evaluates monthly category spending against configured budgets and emits threshold events.
 *
 * <p>The Budget context owns threshold arithmetic and publishes {@link BudgetThresholdReachedV1}
 * events when spending reaches 80% and/or 100% of the allocated budget amount.
 */
@Service
public class BudgetThresholdEvaluator {
    private static final BigDecimal EIGHTY_PERCENT_MULTIPLIER = BigDecimal.valueOf(80);
    private static final BigDecimal HUNDRED_PERCENT_MULTIPLIER = BigDecimal.valueOf(100);

    private final BudgetRepository budgets;
    private final TransactionQueryRepository transactions;
    private final BudgetThresholdEvents events;
    private final UuidGenerator ids;

    /**
     * Constructs the evaluator with its budget, spending projection, event outbox, and ID generator
     * dependencies.
     *
     * @param budgets repository for budget aggregates
     * @param transactions repository for spending projections
     * @param events outbox port for budget threshold events
     * @param ids unique identifier generator
     */
    public BudgetThresholdEvaluator(
            BudgetRepository budgets,
            TransactionQueryRepository transactions,
            BudgetThresholdEvents events,
            UuidGenerator ids) {
        this.budgets = budgets;
        this.transactions = transactions;
        this.events = events;
        this.ids = ids;
    }

    /**
     * Evaluates current spending for one user, category, and month, appending threshold events if 80%
     * or 100% is reached or exceeded.
     *
     * @param userId owner of the budget
     * @param categoryId category evaluated
     * @param month calendar month evaluated
     * @param occurredAt timestamp when the evaluation or mutation occurred
     */
    @Transactional
    public void evaluate(UUID userId, UUID categoryId, YearMonth month, OffsetDateTime occurredAt) {
        // Step 1: Validate input parameters
        if (userId == null || categoryId == null || month == null) {
            return;
        }
        OffsetDateTime evaluationTime = occurredAt != null ? occurredAt : OffsetDateTime.now();

        // Step 2: Query active budget for the specified category and month start
        LocalDate monthStart = month.atDay(1);
        Optional<Budget> budgetOpt = budgets.find(userId, categoryId, monthStart);
        if (budgetOpt.isEmpty()) {
            return;
        }
        Budget budget = budgetOpt.get();
        BigDecimal budgetAmount = budget.amount();
        if (budgetAmount == null || budgetAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        // Step 3: Query current expense spending totals for the whole calendar month
        LocalDate monthEnd = month.atEndOfMonth();
        Map<UUID, BigDecimal> totals = transactions.expenseTotalsByCategory(userId, monthStart, monthEnd);
        BigDecimal spent = totals.getOrDefault(categoryId, BigDecimal.ZERO);

        // Step 4: Evaluate whether 80% and/or 100% threshold is reached
        // spent * 100 >= budgetAmount * 80
        boolean reaches80 =
                spent
                                .multiply(HUNDRED_PERCENT_MULTIPLIER)
                                .compareTo(budgetAmount.multiply(EIGHTY_PERCENT_MULTIPLIER))
                        >= 0;
        // spent >= budgetAmount
        boolean reaches100 = spent.compareTo(budgetAmount) >= 0;

        // Step 5: Emit threshold reached events in order (80 first, then 100 if applicable)
        String monthString = month.toString();
        if (reaches80) {
            events.append(
                    new BudgetThresholdReachedV1(
                            ids.generate(),
                            userId,
                            budget.id(),
                            monthString,
                            EIGHTY_PERCENT_MULTIPLIER.intValueExact(),
                            evaluationTime));
        }
        if (reaches100) {
            events.append(
                    new BudgetThresholdReachedV1(
                            ids.generate(),
                            userId,
                            budget.id(),
                            monthString,
                            HUNDRED_PERCENT_MULTIPLIER.intValueExact(),
                            evaluationTime));
        }
    }
}
