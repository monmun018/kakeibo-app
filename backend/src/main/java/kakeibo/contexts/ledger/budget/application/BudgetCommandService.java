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

/** Coordinates creation and replacement of monthly category budgets. */
@Service
public final class BudgetCommandService {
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

  /** Creates or changes the monthly budget for an owned category. */
  @Transactional
  public void setBudget(SetBudgetCommand command) {
    Category category =
        categories
            .findOwned(command.userId(), command.categoryId())
            .orElseThrow(() -> new NotFoundException("Category not found"));
    LocalDate monthStart = command.month().withDayOfMonth(1);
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
