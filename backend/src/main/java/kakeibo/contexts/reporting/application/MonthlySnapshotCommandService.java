package kakeibo.contexts.reporting.application;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Command service managing monthly report snapshot rebuilds and snapshot queries. */
@Service
public class MonthlySnapshotCommandService {

  private final MonthlySnapshotRepository monthlySnapshotRepository;

  public MonthlySnapshotCommandService(MonthlySnapshotRepository monthlySnapshotRepository) {
    this.monthlySnapshotRepository = monthlySnapshotRepository;
  }

  /** Rebuilds monthly summary snapshots for the month containing the transaction date. */
  @Transactional
  public void rebuildMonth(UUID userId, LocalDate txnDate) {
    if (userId == null || txnDate == null) {
      return;
    }
    rebuildMonth(userId, YearMonth.from(txnDate));
  }

  /** Rebuilds monthly summary snapshots for multiple transaction dates. */
  @Transactional
  public void rebuildMonths(UUID userId, Collection<LocalDate> txnDates) {
    monthlySnapshotRepository.rebuildMonths(userId, txnDates);
  }

  /** Rebuilds monthly summary snapshots for a calendar month. */
  @Transactional
  public void rebuildMonth(UUID userId, YearMonth month) {
    monthlySnapshotRepository.rebuildMonth(userId, month);
  }

  /** Checks whether a currency snapshot exists for the given month. */
  @Transactional(readOnly = true)
  public boolean hasCurrencySnapshot(UUID userId, YearMonth month) {
    return monthlySnapshotRepository.hasCurrencySnapshot(userId, month);
  }

  /** Retrieves currency snapshots for the given month. */
  @Transactional(readOnly = true)
  public List<MonthlySnapshotRepository.CurrencySnapshot> currencySnapshots(
      UUID userId, YearMonth month) {
    return monthlySnapshotRepository.currencySnapshots(userId, month);
  }

  /** Retrieves category snapshots for the given month. */
  @Transactional(readOnly = true)
  public List<MonthlySnapshotRepository.CategorySnapshot> categorySnapshots(
      UUID userId, YearMonth month) {
    return monthlySnapshotRepository.categorySnapshots(userId, month);
  }
}
