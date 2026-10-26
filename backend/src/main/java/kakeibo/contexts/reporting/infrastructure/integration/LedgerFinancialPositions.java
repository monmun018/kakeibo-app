package kakeibo.contexts.reporting.infrastructure.integration;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.finance.application.FinanceRepository;
import kakeibo.contexts.reporting.application.FinancialPositionQuery;
import org.springframework.stereotype.Component;

/** Projects loan principal into net worth; credit-card debt is already represented by wallets. */
@Component
public class LedgerFinancialPositions implements FinancialPositionQuery {
  private final FinanceRepository repo;

  /** Reads finance facts through their persistence boundary. */
  public LedgerFinancialPositions(FinanceRepository repo) {
    this.repo = repo;
  }

  @Override
  public List<Position> positions(UUID user) {
    return repo.load(user, false).book().loans().stream()
        .filter(l -> l.outstanding().signum() != 0)
        .map(
            l ->
                new Position(
                    l.id(),
                    l.counterparty(),
                    "borrow".equals(l.direction()) ? "liability" : "receivable",
                    l.currency(),
                    "borrow".equals(l.direction()) ? l.outstanding().negate() : l.outstanding()))
        .toList();
  }
}
