package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** JPA entity persisting idempotent transaction mutation commands and their resulting transaction IDs. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "transaction_commands")
public class TransactionCommandEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "command_key", nullable = false)
    private String commandKey;

    @Column(name = "command_type", nullable = false)
    private String commandType;

    @Column(name = "result_transaction_id", nullable = false)
    private UUID resultTransactionId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
