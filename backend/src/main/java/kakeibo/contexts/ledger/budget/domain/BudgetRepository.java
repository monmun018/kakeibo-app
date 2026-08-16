package kakeibo.contexts.ledger.budget.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persists monthly budget aggregates. */
public interface BudgetRepository {
  /** Finds the monthly budget for a user and category. */
  Optional<Budget> find(UUID userId, UUID categoryId, LocalDate monthStart);

  /** Returns a user's budgets for a normalized month start. */
  List<Budget> findByUserAndMonth(UUID userId, LocalDate monthStart);

  /** Creates or updates a budget aggregate. */
  Budget save(Budget budget);

  /** Removes the monthly budget for a user and category if present. */
  void delete(UUID userId, UUID categoryId, LocalDate monthStart);
}
