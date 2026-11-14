package kakeibo.contexts.reporting.application;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Command service managing monthly report snapshot rebuilds and snapshot queries.
 *
 * <p>Supports both immediate rebuild execution and transaction-scoped deduplicated rebuild
 * scheduling so multi-row imports or compound mutations rebuild each affected {@code (userId,
 * YearMonth)} at most once before transaction commit.
 */
@Service
public class MonthlySnapshotCommandService {

    private static final Object PENDING_REBUILDS_RESOURCE_KEY =
            MonthlySnapshotCommandService.class.getName() + ".PENDING_REBUILDS";

    private final MonthlySnapshotRepository monthlySnapshotRepository;

    /** Creates the command service with the monthly snapshot repository. */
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
        if (userId == null || txnDates == null || txnDates.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            PendingSnapshotRebuilds pending = getOrRegisterPendingRebuilds();
            for (LocalDate txnDate : txnDates) {
                if (txnDate != null) {
                    pending.clearScheduledMonth(userId, YearMonth.from(txnDate));
                }
            }
        }
        monthlySnapshotRepository.rebuildMonths(userId, txnDates);
    }

    /** Rebuilds monthly summary snapshots for a calendar month. */
    @Transactional
    public void rebuildMonth(UUID userId, YearMonth month) {
        if (userId == null || month == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            getOrRegisterPendingRebuilds().clearScheduledMonth(userId, month);
        }
        monthlySnapshotRepository.rebuildMonth(userId, month);
    }

    /**
     * Purges all existing monthly snapshots for the user and rebuilds only the specified calendar
     * months.
     */
    @Transactional
    public void purgeAndRebuildForUser(UUID userId, Collection<YearMonth> months) {
        if (userId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            getOrRegisterPendingRebuilds().clearScheduledUser(userId);
        }
        monthlySnapshotRepository.purgeAndRebuildUserMonths(userId, months != null ? months : Set.of());
    }

    /**
     * Schedules a deduplicated rebuild for the given user and calendar months within the active
     * transaction, or executes immediately if no transaction synchronization is active.
     */
    @Transactional
    public void scheduleRebuildMonths(UUID userId, Collection<YearMonth> months) {
        if (userId == null || months == null || months.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            NavigableSet<YearMonth> sortedMonths = new TreeSet<>();
            for (YearMonth month : months) {
                if (month != null) {
                    sortedMonths.add(month);
                }
            }
            for (YearMonth month : sortedMonths) {
                monthlySnapshotRepository.rebuildMonth(userId, month);
            }
            return;
        }
        getOrRegisterPendingRebuilds().addMonths(userId, months);
    }

    /**
     * Schedules a full user snapshot purge and selective month rebuild within the active transaction,
     * or executes immediately if no transaction synchronization is active.
     */
    @Transactional
    public void schedulePurgeAndRebuildForUser(UUID userId, Collection<YearMonth> months) {
        if (userId == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            monthlySnapshotRepository.purgeAndRebuildUserMonths(
                    userId, months != null ? months : Set.of());
            return;
        }
        getOrRegisterPendingRebuilds().markPurgeAllAndAddMonths(userId, months);
    }

    /** Checks whether a currency snapshot exists for the given month. */
    @Transactional(readOnly = true)
    public boolean hasCurrencySnapshot(UUID userId, YearMonth month) {
        flushPendingRebuildsIfNecessary(userId);
        return monthlySnapshotRepository.hasCurrencySnapshot(userId, month);
    }

    /** Retrieves currency snapshots for the given month. */
    @Transactional(readOnly = true)
    public List<MonthlySnapshotRepository.CurrencySnapshot> currencySnapshots(
            UUID userId, YearMonth month) {
        flushPendingRebuildsIfNecessary(userId);
        return monthlySnapshotRepository.currencySnapshots(userId, month);
    }

    /** Retrieves category snapshots for the given month. */
    @Transactional(readOnly = true)
    public List<MonthlySnapshotRepository.CategorySnapshot> categorySnapshots(
            UUID userId, YearMonth month) {
        flushPendingRebuildsIfNecessary(userId);
        return monthlySnapshotRepository.categorySnapshots(userId, month);
    }

    /**
     * Flushes any pending scheduled snapshot rebuilds for the user if a read occurs inside the same
     * read-write transaction before commit.
     */
    private void flushPendingRebuildsIfNecessary(UUID userId) {
        if (userId == null
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            return;
        }
        PendingSnapshotRebuilds pending =
                (PendingSnapshotRebuilds)
                        TransactionSynchronizationManager.getResource(PENDING_REBUILDS_RESOURCE_KEY);
        if (pending != null) {
            pending.flushForUser(userId, monthlySnapshotRepository);
        }
    }

    /**
     * Retrieves or binds the transaction-scoped accumulator and registers a {@code beforeCommit}
     * synchronization at {@link Ordered#LOWEST_PRECEDENCE} so all {@code BEFORE_COMMIT} listeners run
     * before the deduplicated flush.
     */
    private PendingSnapshotRebuilds getOrRegisterPendingRebuilds() {
        PendingSnapshotRebuilds existing =
                (PendingSnapshotRebuilds)
                        TransactionSynchronizationManager.getResource(PENDING_REBUILDS_RESOURCE_KEY);
        if (existing != null) {
            return existing;
        }
        PendingSnapshotRebuilds created = new PendingSnapshotRebuilds();
        TransactionSynchronizationManager.bindResource(PENDING_REBUILDS_RESOURCE_KEY, created);
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public int getOrder() {
                        return Ordered.LOWEST_PRECEDENCE;
                    }

                    @Override
                    public void beforeCommit(boolean readOnly) {
                        if (!readOnly) {
                            created.flushAll(monthlySnapshotRepository);
                        }
                    }

                    @Override
                    public void afterCompletion(int status) {
                        if (TransactionSynchronizationManager.hasResource(PENDING_REBUILDS_RESOURCE_KEY)) {
                            TransactionSynchronizationManager.unbindResource(PENDING_REBUILDS_RESOURCE_KEY);
                        }
                    }
                });
        return created;
    }

    /**
     * Transaction-bound accumulator tracking distinct {@code (userId, YearMonth)} rebuild requests
     * and full-user purge requests in deterministic order.
     */
    private static final class PendingSnapshotRebuilds {

        private final NavigableMap<UUID, NavigableSet<YearMonth>> monthsByUser = new TreeMap<>();
        private final NavigableSet<UUID> purgeAllUsers = new TreeSet<>();

        /** Adds non-null months to the user's deduplicated pending rebuild set. */
        void addMonths(UUID userId, Collection<YearMonth> months) {
            if (userId == null || months == null) {
                return;
            }
            NavigableSet<YearMonth> target =
                    monthsByUser.computeIfAbsent(userId, ignored -> new TreeSet<>());
            for (YearMonth month : months) {
                if (month != null) {
                    target.add(month);
                }
            }
        }

        /**
         * Marks a full purge that supersedes previously scheduled month rebuilds for {@code userId}
         * and retains only the supplied non-null months.
         */
        void markPurgeAllAndAddMonths(UUID userId, Collection<YearMonth> months) {
            if (userId == null) {
                return;
            }
            purgeAllUsers.add(userId);
            NavigableSet<YearMonth> target =
                    monthsByUser.computeIfAbsent(userId, ignored -> new TreeSet<>());
            target.clear();
            if (months != null) {
                for (YearMonth month : months) {
                    if (month != null) {
                        target.add(month);
                    }
                }
            }
        }

        void clearScheduledMonth(UUID userId, YearMonth month) {
            if (userId == null || month == null || purgeAllUsers.contains(userId)) {
                return;
            }
            NavigableSet<YearMonth> months = monthsByUser.get(userId);
            if (months != null) {
                months.remove(month);
                if (months.isEmpty()) {
                    monthsByUser.remove(userId);
                }
            }
        }

        void clearScheduledUser(UUID userId) {
            if (userId == null) {
                return;
            }
            purgeAllUsers.remove(userId);
            monthsByUser.remove(userId);
        }

        /** Atomically pops {@code userId}'s pending work and runs either full purge or month rebuilds. */
        void flushForUser(UUID userId, MonthlySnapshotRepository repository) {
            boolean purgeAll = purgeAllUsers.remove(userId);
            NavigableSet<YearMonth> months = monthsByUser.remove(userId);
            if (purgeAll) {
                repository.purgeAndRebuildUserMonths(userId, months != null ? months : Set.of());
            } else if (months != null && !months.isEmpty()) {
                for (YearMonth month : months) {
                    repository.rebuildMonth(userId, month);
                }
            }
        }

        /** Flushes pending rebuilds across all users in deterministic UUID order. */
        void flushAll(MonthlySnapshotRepository repository) {
            // Step 1: Collect all users with pending work in deterministic UUID order
            NavigableSet<UUID> users = new TreeSet<>(monthsByUser.keySet());
            users.addAll(purgeAllUsers);

            // Step 2: Flush each user's deduplicated work
            for (Map.Entry<UUID, NavigableSet<YearMonth>> entry :
                    users.stream()
                            .map(u -> Map.entry(u, monthsByUser.getOrDefault(u, new TreeSet<>())))
                            .toList()) {
                flushForUser(entry.getKey(), repository);
            }
        }
    }
}
