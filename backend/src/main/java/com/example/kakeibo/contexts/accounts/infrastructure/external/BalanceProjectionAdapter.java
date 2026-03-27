package com.example.kakeibo.contexts.accounts.infrastructure.external;

import com.example.kakeibo.contexts.accounts.application.port.BalanceProjectionPort;
import com.example.kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import com.example.kakeibo.contexts.transactions.infrastructure.events.LedgerProjectionService;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class BalanceProjectionAdapter implements BalanceProjectionPort {

    private final LedgerProjectionService ledgerProjectionService;
    private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;

    public BalanceProjectionAdapter(
            LedgerProjectionService ledgerProjectionService,
            MonthlyReportSnapshotApplicationService monthlyReportSnapshotService) {
        this.ledgerProjectionService = ledgerProjectionService;
        this.monthlyReportSnapshotService = monthlyReportSnapshotService;
    }

    @Override
    public void rebuildAfterLedgerWrite(UUID userId, UUID accountId, LocalDate txnDate) {
        ledgerProjectionService.rebuildTransactionProjection(userId, accountId);
        ledgerProjectionService.rebuildBalanceProjection(userId, accountId);
        monthlyReportSnapshotService.rebuildMonth(userId, txnDate);
    }

    @Override
    public void rebuildBalanceOnly(UUID userId, UUID accountId) {
        ledgerProjectionService.rebuildBalanceProjection(userId, accountId);
    }
}
