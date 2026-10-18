package kakeibo.contexts.dataportability.backup.application;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/**
 * In-transaction application event published during backup restoration to synchronize monthly
 * reporting snapshots before the restore transaction commits.
 *
 * @param userId the user performing the restore
 * @param purgeExistingSnapshots true when all existing snapshots for the user must be deleted first
 *     (clean restore)
 * @param affectedMonths the calendar months containing restored or newly merged transactions
 */
public record BackupRestoreReportRebuildEvent(
    UUID userId, boolean purgeExistingSnapshots, Set<YearMonth> affectedMonths) {}
