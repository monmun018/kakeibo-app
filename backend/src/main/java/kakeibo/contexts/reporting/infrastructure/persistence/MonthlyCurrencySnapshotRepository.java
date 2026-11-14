package kakeibo.contexts.reporting.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for {@link MonthlyCurrencySnapshotEntity} aggregates.
 *
 * <p>Uses explicit bulk delete queries before native {@code INSERT ... ON CONFLICT DO UPDATE}
 * queries so Hibernate does not queue deferred entity-delete actions that could execute after the
 * native upsert on transaction commit.
 */
public interface MonthlyCurrencySnapshotRepository
        extends JpaRepository<MonthlyCurrencySnapshotEntity, UUID> {

    /** Finds currency snapshots for a user and calendar month ordered by currency code. */
    List<MonthlyCurrencySnapshotEntity> findByUserIdAndSnapshotMonthOrderByCurrencyAsc(
            UUID userId, LocalDate snapshotMonth);

    /** Checks whether at least one currency snapshot row exists for the user and calendar month. */
    boolean existsByUserIdAndSnapshotMonth(UUID userId, LocalDate snapshotMonth);

    /** Finds all distinct snapshot month start dates stored for the user. */
    @Query(
            "select distinct s.snapshotMonth from MonthlyCurrencySnapshotEntity s where s.userId = :userId")
    List<LocalDate> findDistinctSnapshotMonthsByUserId(@Param("userId") UUID userId);

    /** Bulk-deletes all currency snapshot rows for the user and calendar month. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "delete from MonthlyCurrencySnapshotEntity s where s.userId = :userId and s.snapshotMonth = :snapshotMonth")
    int deleteByUserIdAndSnapshotMonth(
            @Param("userId") UUID userId, @Param("snapshotMonth") LocalDate snapshotMonth);

    /** Bulk-deletes all currency snapshot rows belonging to the user. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from MonthlyCurrencySnapshotEntity s where s.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);

    /** Aggregates and upserts monthly currency snapshots directly from active ledger transactions. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                                        INSERT INTO monthly_currency_snapshots (
                                                id,
                                                user_id,
                                                snapshot_month,
                                                currency,
                                                income_total,
                                                expense_total,
                                                transfer_count,
                                                transaction_count,
                                                created_at,
                                                updated_at
                                        )
                                        SELECT
                                                uuidv7(),
                                                ledger.user_id,
                                                :snapshotMonth,
                                                ledger.currency,
                                                COALESCE(SUM(CASE WHEN ledger.normalized_type = 'INCOME' THEN ledger.amount ELSE 0 END), 0),
                                                COALESCE(SUM(CASE WHEN ledger.normalized_type = 'EXPENSE' THEN ABS(ledger.amount) ELSE 0 END), 0),
                                                COALESCE(SUM(CASE WHEN ledger.normalized_type = 'TRANSFER' THEN 1 ELSE 0 END), 0),
                                                COUNT(*),
                                                NOW(),
                                                NOW()
                                        FROM (
                                                SELECT
                                                        t.user_id,
                                                        t.currency,
                                                        t.amount,
                                                        CASE
                                                                WHEN LOWER(t.type) = 'transfer' THEN 'TRANSFER'
                                                                WHEN LOWER(t.type) = 'expense' THEN 'EXPENSE'
                                                                ELSE 'INCOME'
                                                        END AS normalized_type
                                                FROM transactions t
                                                WHERE t.user_id = :userId
                                                    AND t.deleted_at IS NULL
                                                    AND (t.origin_kind IS NULL OR t.origin_kind != 'account_deletion_transfer')
                                                    AND t.txn_date >= :fromDate
                                                    AND t.txn_date < :toDate
                                        ) ledger

                                        GROUP BY ledger.user_id, ledger.currency
                                        ON CONFLICT (user_id, snapshot_month, currency)
                                        DO UPDATE SET
                                                income_total = EXCLUDED.income_total,
                                                expense_total = EXCLUDED.expense_total,
                                                transfer_count = EXCLUDED.transfer_count,
                                                transaction_count = EXCLUDED.transaction_count,
                                                updated_at = NOW()
                                        """,
            nativeQuery = true)
    int upsertMonthAggregate(
            @Param("userId") UUID userId,
            @Param("snapshotMonth") LocalDate snapshotMonth,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);
}
