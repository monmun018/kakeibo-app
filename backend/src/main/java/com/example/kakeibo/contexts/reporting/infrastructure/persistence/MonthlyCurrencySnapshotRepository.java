package com.example.kakeibo.contexts.reporting.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonthlyCurrencySnapshotRepository extends JpaRepository<MonthlyCurrencySnapshotEntity, UUID> {

    List<MonthlyCurrencySnapshotEntity> findByUserIdAndSnapshotMonthOrderByCurrencyAsc(UUID userId, LocalDate snapshotMonth);

    boolean existsByUserIdAndSnapshotMonth(UUID userId, LocalDate snapshotMonth);

    long deleteByUserIdAndSnapshotMonth(UUID userId, LocalDate snapshotMonth);

    @Modifying
    @Query(
            value = """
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
                            trm.user_id,
                            trm.currency,
                            trm.amount,
                            CASE
                                WHEN LOWER(trm.type) = 'transfer' THEN 'TRANSFER'
                                WHEN LOWER(trm.type) = 'expense' THEN 'EXPENSE'
                                ELSE 'INCOME'
                            END AS normalized_type
                        FROM transaction_read_model trm
                        WHERE trm.user_id = :userId
                          AND trm.txn_date >= :fromDate
                          AND trm.txn_date < :toDate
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
