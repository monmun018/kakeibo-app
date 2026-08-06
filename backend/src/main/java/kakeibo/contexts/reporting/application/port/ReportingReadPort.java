package kakeibo.contexts.reporting.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;

public interface ReportingReadPort {

  List<ReportingTransactionRow> findForMonth(UUID userId, LocalDate fromDate, LocalDate toDate);

  record ReportingTransactionRow(
      UUID categoryId, String type, BigDecimal amount, Currency currency, LocalDate txnDate) {}
}
