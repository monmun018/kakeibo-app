package kakeibo.contexts.reporting.infrastructure.integration;

import kakeibo.contexts.dataportability.backup.application.BackupRestoreReportRebuildEvent;
import kakeibo.contexts.ledger.category.application.CategoryReportRebuildEvent;
import kakeibo.contexts.ledger.transaction.application.TransactionReportRebuildEvent;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Listens for in-transaction ledger and backup restore mutation events and schedules deduplicated
 * monthly reporting snapshot rebuilds within the same database transaction.
 *
 * <p>Events are accumulated per transaction and flushed once in {@code beforeCommit} in
 * deterministic {@code (userId, YearMonth)} order so batch imports rebuild each month at most once
 * and any snapshot failure rolls back the entire mutation transaction.
 */
@Component
public class MonthlySnapshotRebuildConsumer {

    private static final Logger log = LoggerFactory.getLogger(MonthlySnapshotRebuildConsumer.class);

    private final MonthlySnapshotCommandService snapshotCommands;

    /**
     * Creates the consumer with the monthly snapshot command service.
     *
     * @param snapshotCommands service used to schedule or execute monthly snapshot rebuilds
     */
    public MonthlySnapshotRebuildConsumer(MonthlySnapshotCommandService snapshotCommands) {
        this.snapshotCommands = snapshotCommands;
    }

    /**
     * Schedules monthly snapshot rebuilds for all calendar months affected by a transaction mutation.
     *
     * @param event event carrying the user, mutated transaction ID, and affected calendar months
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTransactionMutated(TransactionReportRebuildEvent event) {
        if (event == null || event.affectedMonths() == null || event.affectedMonths().isEmpty()) {
            return;
        }
        log.debug(
                "Scheduling monthly reporting snapshot rebuild for user {} after transaction mutation, months: {}",
                event.userId(),
                event.affectedMonths());
        snapshotCommands.scheduleRebuildMonths(event.userId(), event.affectedMonths());
    }

    /**
     * Schedules monthly snapshot rebuilds for all calendar months affected by a category rename or
     * type update.
     *
     * @param event event carrying the user, updated category ID, and affected calendar months
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCategoryMutated(CategoryReportRebuildEvent event) {
        if (event == null || event.affectedMonths() == null || event.affectedMonths().isEmpty()) {
            return;
        }
        log.info(
                "Scheduling monthly reporting snapshot rebuild for user {} after category {} update, months: {}",
                event.userId(),
                event.categoryId(),
                event.affectedMonths());
        snapshotCommands.scheduleRebuildMonths(event.userId(), event.affectedMonths());
    }

    /**
     * Schedules either a full user snapshot purge-and-rebuild (for {@code CLEAN_RESTORE}) or
     * selective month rebuilds (for {@code MERGE_RESTORE}) within the backup restore transaction.
     *
     * @param event event carrying the user, purge flag, and restored transaction calendar months
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onBackupRestored(BackupRestoreReportRebuildEvent event) {
        if (event == null || event.userId() == null) {
            return;
        }
        if (event.purgeExistingSnapshots()) {
            log.info(
                    "Scheduling full monthly reporting snapshot purge and rebuild for user {} after clean restore, months: {}",
                    event.userId(),
                    event.affectedMonths());
            snapshotCommands.schedulePurgeAndRebuildForUser(event.userId(), event.affectedMonths());
            return;
        }
        if (event.affectedMonths() == null || event.affectedMonths().isEmpty()) {
            return;
        }
        log.info(
                "Scheduling monthly reporting snapshot rebuild for user {} after merge restore, months: {}",
                event.userId(),
                event.affectedMonths());
        snapshotCommands.scheduleRebuildMonths(event.userId(), event.affectedMonths());
    }
}
