package kakeibo.contexts.reporting.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.UUID;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository;
import org.springframework.stereotype.Component;

/** Persistence adapter managing database operations for monthly report summary snapshots. */
@Component
public class JpaMonthlySnapshotRepository implements MonthlySnapshotRepository {

    private static final String ADVISORY_LOCK_NAMESPACE = "monthly_snapshot:";
    private static final String HASH_ALGORITHM_SHA256 = "SHA-256";
    private static final int LONG_BYTE_COUNT = Long.BYTES;

    private final MonthlyCurrencySnapshotRepository monthlyCurrencySnapshotRepository;
    private final MonthlyCategorySnapshotRepository monthlyCategorySnapshotRepository;
    private final EntityManager entityManager;

    /** Creates the repository adapter with snapshot repositories and JPA entity manager. */
    public JpaMonthlySnapshotRepository(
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

        // Step 1: Flush pending Hibernate state so native aggregation queries see the latest ledger
        // rows
        entityManager.flush();

        // Step 2: Acquire a transaction-scoped PostgreSQL advisory lock for (userId, month) to
        // serialize
        // concurrent rebuilds across different accounts or categories in the same month
        acquireMonthAdvisoryLock(userId, month);

        // Step 3: Bulk-delete existing month snapshots and recompute currency and category aggregates
        monthlyCurrencySnapshotRepository.deleteByUserIdAndSnapshotMonth(userId, monthStart);
        monthlyCategorySnapshotRepository.deleteByUserIdAndSnapshotMonth(userId, monthStart);
        monthlyCurrencySnapshotRepository.upsertMonthAggregate(
                userId, monthStart, monthStart, nextMonthStart);
        monthlyCategorySnapshotRepository.upsertMonthAggregate(
                userId, monthStart, monthStart, nextMonthStart);
    }

    @Override
    public void rebuildMonths(UUID userId, Collection<LocalDate> txnDates) {
        if (userId == null || txnDates == null || txnDates.isEmpty()) {
            return;
        }
        // Step 1: Deduplicate and sort calendar months in chronological order to prevent lock deadlocks
        NavigableSet<YearMonth> sortedMonths = new TreeSet<>();
        for (LocalDate txnDate : txnDates) {
            if (txnDate != null) {
                sortedMonths.add(YearMonth.from(txnDate));
            }
        }

        // Step 2: Rebuild each distinct month in ascending order
        for (YearMonth month : sortedMonths) {
            rebuildMonth(userId, month);
        }
    }

    @Override
    public void purgeAndRebuildUserMonths(UUID userId, Collection<YearMonth> monthsToRebuild) {
        if (userId == null) {
            return;
        }
        // Step 1: Flush pending entity changes before inspecting existing snapshot months
        entityManager.flush();

        // Step 2: Collect the union of existing snapshot months and target rebuild months in ascending
        // order so advisory locks are acquired deterministically before any delete/upsert executes
        NavigableSet<YearMonth> monthsToLock = new TreeSet<>();
        NavigableSet<YearMonth> sortedMonthsToRebuild = new TreeSet<>();
        if (monthsToRebuild != null) {
            for (YearMonth month : monthsToRebuild) {
                if (month != null) {
                    monthsToLock.add(month);
                    sortedMonthsToRebuild.add(month);
                }
            }
        }
        for (LocalDate snapshotMonth :
                monthlyCurrencySnapshotRepository.findDistinctSnapshotMonthsByUserId(userId)) {
            if (snapshotMonth != null) {
                monthsToLock.add(YearMonth.from(snapshotMonth));
            }
        }
        for (LocalDate snapshotMonth :
                monthlyCategorySnapshotRepository.findDistinctSnapshotMonthsByUserId(userId)) {
            if (snapshotMonth != null) {
                monthsToLock.add(YearMonth.from(snapshotMonth));
            }
        }

        // Step 3: Acquire transaction-scoped advisory locks for all affected months in ascending order
        for (YearMonth month : monthsToLock) {
            acquireMonthAdvisoryLock(userId, month);
        }

        // Step 4: Purge all existing currency and category snapshots for the user
        monthlyCurrencySnapshotRepository.deleteByUserId(userId);
        monthlyCategorySnapshotRepository.deleteByUserId(userId);

        // Step 5: Rebuild snapshots for each restored calendar month
        for (YearMonth month : sortedMonthsToRebuild) {
            LocalDate monthStart = month.atDay(1);
            LocalDate nextMonthStart = month.plusMonths(1).atDay(1);
            monthlyCurrencySnapshotRepository.upsertMonthAggregate(
                    userId, monthStart, monthStart, nextMonthStart);
            monthlyCategorySnapshotRepository.upsertMonthAggregate(
                    userId, monthStart, monthStart, nextMonthStart);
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
        return monthlyCurrencySnapshotRepository
                .findByUserIdAndSnapshotMonthOrderByCurrencyAsc(userId, month.atDay(1))
                .stream()
                .map(
                        snapshot ->
                                new CurrencySnapshot(
                                        snapshot.getCurrency(), snapshot.getIncomeTotal(), snapshot.getExpenseTotal()))
                .toList();
    }

    @Override
    public List<CategorySnapshot> categorySnapshots(UUID userId, YearMonth month) {
        if (userId == null || month == null) {
            return List.of();
        }
        return monthlyCategorySnapshotRepository
                .findByUserIdAndSnapshotMonthOrderByCurrencyAscCategoryTypeAscCategoryNameAsc(
                        userId, month.atDay(1))
                .stream()
                .map(
                        snapshot ->
                                new CategorySnapshot(
                                        snapshot.getCurrency(),
                                        snapshot.getCategoryId(),
                                        snapshot.getCategoryName(),
                                        snapshot.getCategoryType(),
                                        snapshot.getTotalAmount()))
                .toList();
    }

    /**
     * Acquires a PostgreSQL transaction-scoped advisory lock for the given user and calendar month.
     *
     * <p>The lock is automatically released when the surrounding database transaction commits or
     * rolls back.
     */
    private void acquireMonthAdvisoryLock(UUID userId, YearMonth month) {
        long lockKey = computeAdvisoryLockKey(userId, month);
        entityManager
                .createNativeQuery("SELECT pg_advisory_xact_lock(:lockKey)")
                .setParameter("lockKey", lockKey)
                .getSingleResult();
    }

    /**
     * Computes a deterministic 64-bit signed lock key for a {@code (userId, YearMonth)} pair using
     * the first 8 bytes of its SHA-256 digest.
     */
    static long computeAdvisoryLockKey(UUID userId, YearMonth month) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM_SHA256);
            String rawKey = ADVISORY_LOCK_NAMESPACE + userId + ":" + month;
            byte[] hashBytes = digest.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hashBytes, 0, LONG_BYTE_COUNT).getLong();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 digest algorithm is unavailable", ex);
        }
    }
}
