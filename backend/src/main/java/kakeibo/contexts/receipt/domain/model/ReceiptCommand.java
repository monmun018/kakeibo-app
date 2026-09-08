package kakeibo.contexts.receipt.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Idempotency ledger recording mutation intents and cached responses. */
@Entity
@Table(name = "receipt_commands")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptCommand {

  @Id private UUID id;

  @Column(name = "owner_id", nullable = false)
  private UUID ownerId;

  @Column(name = "idempotency_key", nullable = false, length = 120)
  private String idempotencyKey;

  @Column(name = "command_type", nullable = false, length = 64)
  private String commandType;

  @Column(name = "request_hash", nullable = false, length = 64)
  private String requestHash;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "stored_response", columnDefinition = "jsonb")
  private String storedResponse;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32)
  private ReceiptCommandStatus status = ReceiptCommandStatus.STARTED;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;

  @Column(name = "updated_at", nullable = false)
  private OffsetDateTime updatedAt;
}
