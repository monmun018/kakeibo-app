package com.example.kakeibo.contexts.reporting.infrastructure.external;

import com.example.kakeibo.contexts.reporting.application.port.ReportingReadPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceReportingReadAdapter implements ReportingReadPort {

    private final TransactionReadModelRepository transactionReadModelRepository;

    public PersistenceReportingReadAdapter(TransactionReadModelRepository transactionReadModelRepository) {
        this.transactionReadModelRepository = transactionReadModelRepository;
    }

    @Override
    public List<ReportingTransactionRow> findForMonth(UUID userId, LocalDate fromDate, LocalDate toDate) {
        return transactionReadModelRepository.findForCalendar(userId, fromDate, toDate, null, null, null).stream()
                .map(tx -> new ReportingTransactionRow(
                        tx.getCategoryId(),
                        tx.getType(),
                        tx.getAmount(),
                        com.example.kakeibo.sharedkernel.domain.Currency.of(tx.getCurrency()),
                        tx.getTxnDate()))
                .toList();
    }
}
