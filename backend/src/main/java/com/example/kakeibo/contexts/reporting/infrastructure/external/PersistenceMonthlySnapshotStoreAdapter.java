package com.example.kakeibo.contexts.reporting.infrastructure.external;

import com.example.kakeibo.contexts.reporting.application.port.MonthlySnapshotStorePort;
import com.example.kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCategorySnapshotRepository;
import com.example.kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCurrencySnapshotRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceMonthlySnapshotStoreAdapter implements MonthlySnapshotStorePort {

    private final MonthlyCurrencySnapshotRepository monthlyCurrencySnapshotRepository;
    private final MonthlyCategorySnapshotRepository monthlyCategorySnapshotRepository;
    private final EntityManager entityManager;

    public PersistenceMonthlySnapshotStoreAdapter(
            MonthlyCurrencySnapshotRepository monthlyCurrencySnapshotRepository,
            MonthlyCategorySnapshotRepository monthlyCategorySnapshotRepository,
            EntityManager entityManager) {
        this.monthlyCurrencySnapshotRepository = monthlyCurrencySnapshotRepository;
        this.monthlyCategorySnapshotRepository = monthlyCategorySnapshotRepository;
        this.entityManager = entityManager;
    }

    @Override
    public void rebuildMonth(UUID userId, YearMonth month) {
        if (userId == null || month == null) {
            return;
        }
        LocalDate monthStart = month.atDay(1);
        LocalDate nextMonthStart = month.plusMonths(1).atDay(1);
        entityManager.flush();
        monthlyCurrencySnapshotRepository.deleteByUserIdAndSnapshotMonth(userId, monthStart);
        monthlyCategorySnapshotRepository.deleteByUserIdAndSnapshotMonth(userId, monthStart);
        monthlyCurrencySnapshotRepository.upsertMonthAggregate(userId, monthStart, monthStart, nextMonthStart);
        monthlyCategorySnapshotRepository.upsertMonthAggregate(userId, monthStart, monthStart, nextMonthStart);
    }

    @Override
    public void rebuildMonths(UUID userId, Collection<LocalDate> txnDates) {
        if (userId == null || txnDates == null || txnDates.isEmpty()) {
            return;
        }
        Set<YearMonth> months = new LinkedHashSet<>();
        for (LocalDate txnDate : txnDates) {
            if (txnDate != null) {
                months.add(YearMonth.from(txnDate));
            }
        }
        for (YearMonth month : months) {
            rebuildMonth(userId, month);
        }
    }

    @Override
    public boolean hasCurrencySnapshot(UUID userId, YearMonth month) {
        return userId != null
                && month != null
                && monthlyCurrencySnapshotRepository.existsByUserIdAndSnapshotMonth(userId, month.atDay(1));
    }

    @Override
    public List<CurrencySnapshot> currencySnapshots(UUID userId, YearMonth month) {
        if (userId == null || month == null) {
            return List.of();
        }
        return monthlyCurrencySnapshotRepository.findByUserIdAndSnapshotMonthOrderByCurrencyAsc(userId, month.atDay(1)).stream()
                .map(snapshot -> new CurrencySnapshot(
                        snapshot.getCurrency(),
                        snapshot.getIncomeTotal(),
                        snapshot.getExpenseTotal()))
                .toList();
    }

    @Override
    public List<CategorySnapshot> categorySnapshots(UUID userId, YearMonth month) {
        if (userId == null || month == null) {
            return List.of();
        }
        return monthlyCategorySnapshotRepository.findByUserIdAndSnapshotMonthOrderByCurrencyAscCategoryTypeAscCategoryNameAsc(
                        userId, month.atDay(1)).stream()
                .map(snapshot -> new CategorySnapshot(
                        snapshot.getCurrency(),
                        snapshot.getCategoryId(),
                        snapshot.getCategoryName(),
                        snapshot.getCategoryType(),
                        snapshot.getTotalAmount()))
                .toList();
    }
}
