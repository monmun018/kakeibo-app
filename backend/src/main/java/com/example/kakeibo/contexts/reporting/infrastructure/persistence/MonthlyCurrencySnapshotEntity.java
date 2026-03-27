package com.example.kakeibo.contexts.reporting.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "monthly_currency_snapshots")
public class MonthlyCurrencySnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "snapshot_month", nullable = false)
    private LocalDate snapshotMonth;

    @Column(name = "currency", nullable = false)
    private String currency;

    @Column(name = "income_total", nullable = false)
    private BigDecimal incomeTotal;

    @Column(name = "expense_total", nullable = false)
    private BigDecimal expenseTotal;

    @Column(name = "transfer_count", nullable = false)
    private long transferCount;

    @Column(name = "transaction_count", nullable = false)
    private long transactionCount;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
