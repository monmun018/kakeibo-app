package com.example.kakeibo.contexts.reporting.application.port;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ReportingReadPort {

    List<ReportingTransactionRow> findForMonth(UUID userId, LocalDate fromDate, LocalDate toDate);

    record ReportingTransactionRow(
            UUID categoryId,
            String type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate) {
    }
}
