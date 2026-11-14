package kakeibo.contexts.reporting.infrastructure.integration;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.reporting.application.ReportingQueryRepository;
import org.springframework.stereotype.Component;

/** Integration adapter mapping Ledger transaction queries to Reporting read projections. */
@Component
public class LedgerReportingQueryRepository implements ReportingQueryRepository {

    private final TransactionQueryRepository transactions;

    public LedgerReportingQueryRepository(TransactionQueryRepository transactions) {
        this.transactions = transactions;
    }

    @Override
    public List<ReportingTransactionRow> findForMonth(
            UUID userId, LocalDate fromDate, LocalDate toDate) {
        return transactions.findForCalendar(userId, fromDate, toDate, null, null, null).stream()
                .filter(tx -> !"account_deletion_transfer".equalsIgnoreCase(tx.originKind()))
                .map(
                        tx ->
                                new ReportingTransactionRow(
                                        tx.categoryId(),
                                        tx.type().name().toLowerCase(Locale.ROOT),
                                        tx.amount(),
                                        tx.currency(),
                                        tx.txnDate()))
                .toList();
    }
}
