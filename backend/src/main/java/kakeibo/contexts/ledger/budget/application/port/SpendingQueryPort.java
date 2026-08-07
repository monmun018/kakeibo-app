package kakeibo.contexts.ledger.budget.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

public interface SpendingQueryPort {

  Map<UUID, BigDecimal> expenseTotalsByCategory(
      UUID userId, LocalDate startDate, LocalDate endDate);
}
