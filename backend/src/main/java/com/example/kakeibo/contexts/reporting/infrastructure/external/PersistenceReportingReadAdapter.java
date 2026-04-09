package com.example.kakeibo.contexts.reporting.infrastructure.external;

import com.example.kakeibo.contexts.reporting.application.port.ReportingReadPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceReportingReadAdapter implements ReportingReadPort {

    private final TransactionRepository transactionRepository;

    public PersistenceReportingReadAdapter(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Override
    public List<ReportingTransactionRow> findForMonth(UUID userId, LocalDate fromDate, LocalDate toDate) {
        return transactionRepository.findVisibleByFilters(userId, fromDate, toDate, null, null, null).stream()
                .map(tx -> new ReportingTransactionRow(
                        tx.getCategory() != null ? tx.getCategory().getId() : null,
                        tx.getType(),
                        tx.getAmount(),
                        com.example.kakeibo.sharedkernel.domain.Currency.of(tx.getCurrency()),
                        tx.getTxnDate()))
                .toList();
    }
}
