package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Persistence contract for monthly report currency and category summary snapshots. */
public interface MonthlySnapshotRepository {

    /** Rebuilds monthly summary snapshots for a single calendar month. */
    void rebuildMonth(UUID userId, YearMonth month);

    /** Rebuilds monthly summary snapshots for multiple transaction dates. */
    void rebuildMonths(UUID userId, Collection<LocalDate> txnDates);

    /**
     * Purges all existing monthly currency and category snapshots for the user and rebuilds only the
     * specified calendar months from active ledger transactions.
     *
     * @param userId owner of the monthly snapshots
     * @param monthsToRebuild calendar months that contain active transactions after the mutation
     */
    void purgeAndRebuildUserMonths(UUID userId, Collection<YearMonth> monthsToRebuild);

    /** Checks whether a currency snapshot exists for the given user and month. */
    boolean hasCurrencySnapshot(UUID userId, YearMonth month);

    /** Retrieves currency summary snapshots for the given user and month. */
    List<CurrencySnapshot> currencySnapshots(UUID userId, YearMonth month);

    /** Retrieves category summary snapshots for the given user and month. */
    List<CategorySnapshot> categorySnapshots(UUID userId, YearMonth month);

    /** Currency snapshot projection. */
    record CurrencySnapshot(String currency, BigDecimal incomeTotal, BigDecimal expenseTotal) {}

    /** Category snapshot projection. */
    record CategorySnapshot(
            String currency,
            UUID categoryId,
            String categoryName,
            String categoryType,
            BigDecimal totalAmount) {}
}
