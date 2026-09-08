package kakeibo.contexts.receipt.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Strictly monotonic per-user sequence cursor allocator for ordered event streaming. */
@Entity
@Table(name = "receipt_event_cursors")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEventCursor {

  @Id
  @Column(name = "owner_id")
  private UUID ownerId;

  @Column(name = "last_sequence", nullable = false)
  private Long lastSequence = 0L;

  @Column(name = "updated_at", nullable = false)
  private OffsetDateTime updatedAt;

  public ReceiptEventCursor(UUID ownerId, Long lastSequence) {
    this.ownerId = ownerId;
    this.lastSequence = lastSequence;
    this.updatedAt = OffsetDateTime.now();
  }
}
