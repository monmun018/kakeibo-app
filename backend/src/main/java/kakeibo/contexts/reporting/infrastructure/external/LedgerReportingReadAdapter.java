package kakeibo.contexts.reporting.infrastructure.external;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.port.TransactionReadPort;
import kakeibo.contexts.reporting.application.port.ReportingReadPort;
import org.springframework.stereotype.Component;

@Component
public class LedgerReportingReadAdapter implements ReportingReadPort {

  private final TransactionReadPort transactions;

  public LedgerReportingReadAdapter(TransactionReadPort transactions) {
    this.transactions = transactions;
  }

  @Override
  public List<ReportingTransactionRow> findForMonth(
      UUID userId, LocalDate fromDate, LocalDate toDate) {
    return transactions.findForCalendar(userId, fromDate, toDate, null, null, null).stream()
        .map(
            tx ->
                new ReportingTransactionRow(
                    tx.categoryId(), tx.type(), tx.amount(), tx.currency(), tx.txnDate()))
        .toList();
  }
}
