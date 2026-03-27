package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "transaction_read_model")
public class TransactionReadModelEntity {

    @Id
    @Column(name = "entry_id")
    private UUID entryId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false)
    private String currency;

    @Column(name = "txn_date", nullable = false)
    private LocalDate txnDate;

    @Column(name = "note")
    private String note;

    @Column(name = "transfer_group_id")
    private UUID transferGroupId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
