package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;

/**
 * Projection-oriented read repository contract for querying reporting transactions across date
 * ranges.
 */
public interface ReportingQueryRepository {

    /**
     * Retrieves transaction rows for monthly summary reporting within the specified date range.
     *
     * @param userId owner of the transactions
     * @param fromDate start date inclusive
     * @param toDate end date inclusive
     * @return list of lightweight reporting transaction rows
     */
    List<ReportingTransactionRow> findForMonth(UUID userId, LocalDate fromDate, LocalDate toDate);

    /** Lightweight transaction record projection optimized for reporting read-side calculations. */
    record ReportingTransactionRow(
            UUID categoryId, String type, BigDecimal amount, Currency currency, LocalDate txnDate) {}
}
