package kakeibo.contexts.ledger.budget.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Combines monthly budget aggregates with transaction spending totals for read responses. */
@Service
public class BudgetQueryService {
    private final BudgetRepository budgets;
    private final TransactionQueryRepository transactions;

    /** Creates the budget query boundary with the owning transaction projection. */
    public BudgetQueryService(BudgetRepository budgets, TransactionQueryRepository transactions) {
        this.budgets = budgets;
        this.transactions = transactions;
    }

    /** Returns monthly budgets with spent, remaining, and percentage values calculated. */
    @Transactional(readOnly = true)
    public List<BudgetResult> getBudgets(GetBudgetsQuery query) {
        LocalDate start = query.month().withDayOfMonth(1);
        LocalDate end = query.month().withDayOfMonth(query.month().lengthOfMonth());
        Map<UUID, BigDecimal> totals = transactions.expenseTotalsByCategory(query.userId(), start, end);
        return budgets.findByUserAndMonth(query.userId(), start).stream()
                .map(
                        budget -> {
                            BigDecimal spent = totals.getOrDefault(budget.categoryId(), BigDecimal.ZERO);
                            BigDecimal remaining = budget.amount().subtract(spent);
                            double percentage = computeSpentPercentage(budget.amount(), spent);
                            return new BudgetResult(
                                    budget.id(),
                                    budget.categoryId(),
                                    budget.categoryName(),
                                    budget.amount(),
                                    spent,
                                    remaining,
                                    percentage);
                        })
                .toList();
    }

    private double computeSpentPercentage(BigDecimal budgetAmount, BigDecimal spent) {
        if (budgetAmount.signum() == 0) {
            return 0;
        }
        BigDecimal ratio = spent.divide(budgetAmount, 4, RoundingMode.HALF_UP);
        return ratio.doubleValue() * 100;
    }

    /** Identifies the user and calendar month whose budgets are requested. */
    public record GetBudgetsQuery(UUID userId, LocalDate month) {}

    /** Carries a monthly budget and its calculated spending status. */
    public record BudgetResult(
            UUID id,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            BigDecimal spent,
            BigDecimal remaining,
            double percentage) {}
}
