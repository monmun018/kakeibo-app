package kakeibo.contexts.reporting.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for {@link MonthlyCategorySnapshotEntity} aggregates.
 *
 * <p>Uses explicit bulk delete queries before native {@code INSERT ... ON CONFLICT DO UPDATE}
 * queries so Hibernate does not queue deferred entity-delete actions that could execute after the
 * native upsert on transaction commit.
 */
public interface MonthlyCategorySnapshotRepository
        extends JpaRepository<MonthlyCategorySnapshotEntity, UUID> {

    /** Finds category snapshots for a user and calendar month ordered by currency, type, and name. */
    List<MonthlyCategorySnapshotEntity>
            findByUserIdAndSnapshotMonthOrderByCurrencyAscCategoryTypeAscCategoryNameAsc(
                    UUID userId, LocalDate snapshotMonth);

    /** Finds all distinct snapshot month start dates stored for the user. */
    @Query(
            "select distinct s.snapshotMonth from MonthlyCategorySnapshotEntity s where s.userId = :userId")
    List<LocalDate> findDistinctSnapshotMonthsByUserId(@Param("userId") UUID userId);

    /** Bulk-deletes all category snapshot rows for the user and calendar month. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "delete from MonthlyCategorySnapshotEntity s where s.userId = :userId and s.snapshotMonth = :snapshotMonth")
    int deleteByUserIdAndSnapshotMonth(
            @Param("userId") UUID userId, @Param("snapshotMonth") LocalDate snapshotMonth);

    /** Bulk-deletes all category snapshot rows belonging to the user. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from MonthlyCategorySnapshotEntity s where s.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);

    /** Aggregates and upserts monthly category snapshots directly from active ledger transactions. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                                        INSERT INTO monthly_category_snapshots (
                                                id,
                                                user_id,
                                                snapshot_month,
                                                currency,
                                                category_id,
                                                category_name,
                                                category_type,
                                                total_amount,
                                                transaction_count,
                                                created_at,
                                                updated_at
                                        )
                                        SELECT
                                                uuidv7(),
                                                ledger.user_id,
                                                :snapshotMonth,
                                                ledger.currency,
                                                ledger.category_id,
                                                MAX(ledger.category_name),
                                                MAX(ledger.category_type),
                                                COALESCE(SUM(ledger.amount), 0),
                                                COUNT(*),
                                                NOW(),
                                                NOW()
                                        FROM (
                                                SELECT
                                                        t.user_id,
                                                        t.currency,
                                                        t.category_id,
                                                        t.amount,
                                                        COALESCE(c.name, 'Unknown') AS category_name,
                                                        LOWER(COALESCE(
                                                                c.type,
                                                                CASE WHEN LOWER(t.type) = 'expense' THEN 'expense' ELSE 'income' END
                                                        )) AS category_type
                                                FROM transactions t
                                                LEFT JOIN categories c ON c.id = t.category_id
                                                WHERE t.user_id = :userId
                                                    AND t.deleted_at IS NULL
                                                    AND (t.origin_kind IS NULL OR t.origin_kind != 'account_deletion_transfer')
                                                    AND t.txn_date >= :fromDate
                                                    AND t.txn_date < :toDate
                                                    AND t.category_id IS NOT NULL
                                                    AND LOWER(t.type) <> 'transfer'
                                        ) ledger

                                        GROUP BY ledger.user_id, ledger.currency, ledger.category_id
                                        ON CONFLICT (user_id, snapshot_month, currency, category_id)
                                        DO UPDATE SET
                                                category_name = EXCLUDED.category_name,
                                                category_type = EXCLUDED.category_type,
                                                total_amount = EXCLUDED.total_amount,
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
