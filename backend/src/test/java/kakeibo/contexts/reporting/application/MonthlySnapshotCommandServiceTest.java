package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MonthlySnapshotCommandServiceTest {

  @Mock private MonthlySnapshotRepository monthlySnapshotRepository;

  @InjectMocks private MonthlySnapshotCommandService service;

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
}
