package kakeibo.contexts.reporting.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonthlyCurrencySnapshotRepository
    extends JpaRepository<MonthlyCurrencySnapshotEntity, UUID> {

  List<MonthlyCurrencySnapshotEntity> findByUserIdAndSnapshotMonthOrderByCurrencyAsc(
      UUID userId, LocalDate snapshotMonth);

  boolean existsByUserIdAndSnapshotMonth(UUID userId, LocalDate snapshotMonth);

  long deleteByUserIdAndSnapshotMonth(UUID userId, LocalDate snapshotMonth);

  @Modifying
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
                        uuid_generate_v4(),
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
