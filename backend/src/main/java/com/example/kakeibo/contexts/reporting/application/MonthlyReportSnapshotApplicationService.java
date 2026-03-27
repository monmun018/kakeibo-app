package com.example.kakeibo.contexts.reporting.application;

import com.example.kakeibo.contexts.reporting.application.port.MonthlySnapshotStorePort;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonthlyReportSnapshotApplicationService {

    private final MonthlySnapshotStorePort monthlySnapshotStorePort;

    public MonthlyReportSnapshotApplicationService(MonthlySnapshotStorePort monthlySnapshotStorePort) {
        this.monthlySnapshotStorePort = monthlySnapshotStorePort;
    }

    @Transactional
    public void rebuildMonth(UUID userId, LocalDate txnDate) {
        if (userId == null || txnDate == null) {
            return;
        }
        rebuildMonth(userId, YearMonth.from(txnDate));
    }

    @Transactional
    public void rebuildMonths(UUID userId, Collection<LocalDate> txnDates) {
        monthlySnapshotStorePort.rebuildMonths(userId, txnDates);
    }

    @Transactional
    public void rebuildMonth(UUID userId, YearMonth month) {
        monthlySnapshotStorePort.rebuildMonth(userId, month);
    }

    @Transactional(readOnly = true)
    public boolean hasCurrencySnapshot(UUID userId, YearMonth month) {
        return monthlySnapshotStorePort.hasCurrencySnapshot(userId, month);
    }

    @Transactional(readOnly = true)
    public List<MonthlySnapshotStorePort.CurrencySnapshot> currencySnapshots(UUID userId, YearMonth month) {
        return monthlySnapshotStorePort.currencySnapshots(userId, month);
    }

    @Transactional(readOnly = true)
    public List<MonthlySnapshotStorePort.CategorySnapshot> categorySnapshots(UUID userId, YearMonth month) {
        return monthlySnapshotStorePort.categorySnapshots(userId, month);
    }
}
