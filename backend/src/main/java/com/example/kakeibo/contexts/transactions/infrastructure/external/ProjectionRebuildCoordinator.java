package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import com.example.kakeibo.contexts.transactions.application.LedgerMutationProjectionCoordinator;
import com.example.kakeibo.contexts.transactions.infrastructure.events.LedgerProjectionService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ProjectionRebuildCoordinator implements LedgerMutationProjectionCoordinator {

    private final LedgerProjectionService ledgerProjectionService;
    private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;

    public ProjectionRebuildCoordinator(
            LedgerProjectionService ledgerProjectionService,
            MonthlyReportSnapshotApplicationService monthlyReportSnapshotService) {
        this.ledgerProjectionService = ledgerProjectionService;
        this.monthlyReportSnapshotService = monthlyReportSnapshotService;
    }

    @Override
    public void rebuildAfterMutation(UUID userId, Collection<UUID> accountIds, Collection<LocalDate> txnDates) {
        Set<UUID> distinctAccountIds = new LinkedHashSet<>(accountIds);
        for (UUID accountId : distinctAccountIds) {
            if (accountId == null) {
                continue;
            }
            ledgerProjectionService.rebuildTransactionProjection(userId, accountId);
            ledgerProjectionService.rebuildBalanceProjection(userId, accountId);
        }
        monthlyReportSnapshotService.rebuildMonths(userId, txnDates);
    }
}
