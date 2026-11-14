package kakeibo.contexts.ledger.budget.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.domain.Budget;
import kakeibo.contexts.ledger.budget.domain.BudgetRepository;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates creation, replacement, and clearing of monthly category budgets. */
@Service
public class BudgetCommandService {
    private final BudgetRepository budgets;
    private final CategoryRepository categories;
    private final Clock clock;

    /** Creates the monthly-budget mutation boundary with an application clock. */
    public BudgetCommandService(
            BudgetRepository budgets, CategoryRepository categories, Clock clock) {
        this.budgets = budgets;
        this.categories = categories;
        this.clock = clock;
    }

    /**
     * Creates, updates, or deletes the monthly budget for an owned category. If the configured amount
     * is zero or negative, the budget is removed.
     */
    @Transactional
    public void setBudget(SetBudgetCommand command) {
        // Step 1: Verify category ownership
        Category category =
                categories
                        .findOwned(command.userId(), command.categoryId())
                        .orElseThrow(() -> new NotFoundException("Category not found"));

        // Step 2: Normalize to the first day of the month
        LocalDate monthStart = command.month().withDayOfMonth(1);

        // Step 3: If amount is zero or negative, delete the budget entry
        if (command.amount().compareTo(BigDecimal.ZERO) <= 0) {
            budgets.delete(command.userId(), category.id(), monthStart);
            return;
        }

        // Step 4: Create or update the monthly budget aggregate
        OffsetDateTime now = OffsetDateTime.now(clock);
        Budget budget =
                budgets
                        .find(command.userId(), category.id(), monthStart)
                        .map(current -> current.changeAmount(command.amount(), now))
                        .orElseGet(
                                () ->
                                        Budget.monthly(
                                                command.userId(),
                                                category.id(),
                                                category.name(),
                                                command.amount(),
                                                monthStart,
                                                now));
        budgets.save(budget);
    }

    /** Identifies the owned category, amount, and month for a monthly budget. */
    public record SetBudgetCommand(
            UUID userId, UUID categoryId, BigDecimal amount, LocalDate month) {}
}
