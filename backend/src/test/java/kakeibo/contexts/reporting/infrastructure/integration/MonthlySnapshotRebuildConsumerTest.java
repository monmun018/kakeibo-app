package kakeibo.contexts.reporting.infrastructure.integration;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.BackupRestoreReportRebuildEvent;
import kakeibo.contexts.ledger.category.application.CategoryReportRebuildEvent;
import kakeibo.contexts.ledger.transaction.application.TransactionReportRebuildEvent;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MonthlySnapshotRebuildConsumerTest {

    @Mock private MonthlySnapshotCommandService snapshotCommands;

    @InjectMocks private MonthlySnapshotRebuildConsumer consumer;

    @Test
    void onTransactionMutated_schedulesRebuildMonths() {
        UUID userId = UUID.randomUUID();
        Set<YearMonth> months = Set.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8));

        consumer.onTransactionMutated(new TransactionReportRebuildEvent(userId, months));

        verify(snapshotCommands).scheduleRebuildMonths(userId, months);
    }

    @Test
    void onCategoryMutated_schedulesRebuildMonths() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Set<YearMonth> months = Set.of(YearMonth.of(2026, 8));

        consumer.onCategoryMutated(new CategoryReportRebuildEvent(userId, categoryId, months));

        verify(snapshotCommands).scheduleRebuildMonths(userId, months);
    }

    @Test
    void onBackupRestored_cleanRestoreSchedulesPurgeAndRebuildEvenWhenMonthsAreEmpty() {
        UUID userId = UUID.randomUUID();

        consumer.onBackupRestored(new BackupRestoreReportRebuildEvent(userId, true, Set.of()));

        verify(snapshotCommands).schedulePurgeAndRebuildForUser(userId, Set.of());
    }

    @Test
    void onBackupRestored_mergeRestoreSchedulesRebuildWhenMonthsPresentAndSkipsWhenEmpty() {
        UUID userId = UUID.randomUUID();
        Set<YearMonth> months = Set.of(YearMonth.of(2026, 8));

        consumer.onBackupRestored(new BackupRestoreReportRebuildEvent(userId, false, Set.of()));
        verifyNoInteractions(snapshotCommands);

        consumer.onBackupRestored(new BackupRestoreReportRebuildEvent(userId, false, months));
        verify(snapshotCommands).scheduleRebuildMonths(userId, months);
    }
}
