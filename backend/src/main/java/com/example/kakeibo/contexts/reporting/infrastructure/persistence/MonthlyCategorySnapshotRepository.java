package com.example.kakeibo.contexts.reporting.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonthlyCategorySnapshotRepository extends JpaRepository<MonthlyCategorySnapshotEntity, UUID> {

    List<MonthlyCategorySnapshotEntity> findByUserIdAndSnapshotMonthOrderByCurrencyAscCategoryTypeAscCategoryNameAsc(
            UUID userId, LocalDate snapshotMonth);

    long deleteByUserIdAndSnapshotMonth(UUID userId, LocalDate snapshotMonth);

    @Modifying
    @Query(
            value = """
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
                        uuid_generate_v4(),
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
                            trm.user_id,
                            trm.currency,
                            trm.category_id,
                            trm.amount,
                            COALESCE(c.name, 'Unknown') AS category_name,
                            LOWER(COALESCE(
                                c.type,
                                CASE WHEN LOWER(trm.type) = 'expense' THEN 'expense' ELSE 'income' END
                            )) AS category_type
                        FROM transaction_read_model trm
                        LEFT JOIN categories c ON c.id = trm.category_id
                        WHERE trm.user_id = :userId
                          AND trm.txn_date >= :fromDate
                          AND trm.txn_date < :toDate
                          AND trm.category_id IS NOT NULL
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
