package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class MonthlySnapshotCommandServiceTest {

    @Mock private MonthlySnapshotRepository monthlySnapshotRepository;

    @InjectMocks private MonthlySnapshotCommandService service;

    @AfterEach
    void cleanupTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            for (TransactionSynchronization sync :
                    TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }

    @Test
    void rebuildMonth_delegatesToRepositoryWithYearMonth() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 8);

        service.rebuildMonth(userId, month);

        verify(monthlySnapshotRepository).rebuildMonth(userId, month);
    }

    @Test
    void rebuildMonth_withLocalDate_convertsToYearMonth() {
        UUID userId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 8, 15);

        service.rebuildMonth(userId, date);

        verify(monthlySnapshotRepository).rebuildMonth(userId, YearMonth.of(2026, 8));
    }

    @Test
    void currencySnapshots_delegatesToRepository() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 8);
        when(monthlySnapshotRepository.currencySnapshots(userId, month)).thenReturn(List.of());

        List<MonthlySnapshotRepository.CurrencySnapshot> result =
                service.currencySnapshots(userId, month);

        assertThat(result).isEmpty();
        verify(monthlySnapshotRepository).currencySnapshots(userId, month);
    }

    @Test
    void scheduleRebuildMonths_deduplicatesAndFlushesInAscendingOrderOnBeforeCommit() {
        UUID userId = UUID.randomUUID();
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);
        YearMonth september = YearMonth.of(2026, 9);

        TransactionSynchronizationManager.initSynchronization();

        service.scheduleRebuildMonths(userId, List.of(september, july));
        service.scheduleRebuildMonths(userId, List.of(august, july, september));
        service.scheduleRebuildMonths(userId, List.of(august));

        verifyNoInteractions(monthlySnapshotRepository);

        for (TransactionSynchronization sync :
                TransactionSynchronizationManager.getSynchronizations()) {
            sync.beforeCommit(false);
        }

        InOrder order = inOrder(monthlySnapshotRepository);
        order.verify(monthlySnapshotRepository, times(1)).rebuildMonth(userId, july);
        order.verify(monthlySnapshotRepository, times(1)).rebuildMonth(userId, august);
        order.verify(monthlySnapshotRepository, times(1)).rebuildMonth(userId, september);
        order.verifyNoMoreInteractions();
    }

    @Test
    void schedulePurgeAndRebuildForUser_supersedesMonthRebuildsAndPurgesOnBeforeCommit() {
        UUID userId = UUID.randomUUID();
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);

        TransactionSynchronizationManager.initSynchronization();

        service.scheduleRebuildMonths(userId, Set.of(july));
        service.schedulePurgeAndRebuildForUser(userId, Set.of(august));

        for (TransactionSynchronization sync :
                TransactionSynchronizationManager.getSynchronizations()) {
            sync.beforeCommit(false);
        }

        verify(monthlySnapshotRepository, times(1)).purgeAndRebuildUserMonths(userId, Set.of(august));
        verify(monthlySnapshotRepository, never()).rebuildMonth(userId, july);
        verify(monthlySnapshotRepository, never()).rebuildMonth(userId, august);
    }

    @Test
    void readingSnapshotsInsideReadWriteTransactionFlushesPendingRebuildsOnce() {
        UUID userId = UUID.randomUUID();
        YearMonth august = YearMonth.of(2026, 8);

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);

        service.scheduleRebuildMonths(userId, Set.of(august));
        service.hasCurrencySnapshot(userId, august);

        for (TransactionSynchronization sync :
                TransactionSynchronizationManager.getSynchronizations()) {
            sync.beforeCommit(false);
        }

        verify(monthlySnapshotRepository, times(1)).rebuildMonth(userId, august);
        verify(monthlySnapshotRepository, times(1)).hasCurrencySnapshot(userId, august);
    }
}
