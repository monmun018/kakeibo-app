package kakeibo.contexts.reporting.infrastructure.integration;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountDeletedReportRebuildEvent;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountDeletedReportRebuildConsumerTest {

    @Mock private MonthlySnapshotCommandService snapshotCommands;

    private AccountDeletedReportRebuildConsumer consumer;

    private final UUID userId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        consumer = new AccountDeletedReportRebuildConsumer(snapshotCommands);
    }

    @Test
    void onAccountDeletedRebuildsAllAffectedMonths() {
        Set<YearMonth> months = Set.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8));
        AccountDeletedReportRebuildEvent event =
                new AccountDeletedReportRebuildEvent(userId, accountId, months);

        consumer.onAccountDeleted(event);

        verify(snapshotCommands).rebuildMonth(userId, YearMonth.of(2026, 7));
        verify(snapshotCommands).rebuildMonth(userId, YearMonth.of(2026, 8));
    }

    @Test
    void onAccountDeletedIgnoresEmptyMonths() {
        AccountDeletedReportRebuildEvent event =
                new AccountDeletedReportRebuildEvent(userId, accountId, Set.of());

        consumer.onAccountDeleted(event);

        verify(snapshotCommands, never()).rebuildMonth(any(UUID.class), any(YearMonth.class));
    }

    @Test
    void failedRebuildAbortsDeletionInsteadOfSilentlyLeavingStaleReports() {
        YearMonth month1 = YearMonth.of(2026, 7);
        YearMonth month2 = YearMonth.of(2026, 8);
        Set<YearMonth> months = Set.of(month1, month2);
        AccountDeletedReportRebuildEvent event =
                new AccountDeletedReportRebuildEvent(userId, accountId, months);

        doThrow(new RuntimeException("Simulated DB error"))
                .when(snapshotCommands)
                .rebuildMonth(userId, month1);

        Assertions.assertThatThrownBy(() -> consumer.onAccountDeleted(event))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Simulated DB error");
    }
}
