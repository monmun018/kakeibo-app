package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Supplies non-wallet receivables and liabilities without counting card wallet balances twice. */
public interface FinancialPositionQuery {
  /** Returns signed positions belonging only to the supplied owner. */
  List<Position> positions(UUID userId);

  /** A positive receivable or negative liability in its native currency. */
  record Position(UUID id, String name, String type, String currency, BigDecimal balance) {}
}
