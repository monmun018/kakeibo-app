package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ledger_commands")
public class LedgerCommandEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "command_key", nullable = false)
    private String commandKey;

    @Column(name = "command_type", nullable = false)
    private String commandType;

    @Column(name = "result_entry_ids", nullable = false)
    private String resultEntryIds;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
