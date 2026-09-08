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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Audit log of an individual autosave revision made to a draft. */
@Entity
@Table(name = "receipt_draft_revisions")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraftRevision {

  @Id private UUID id;

  @Column(name = "draft_id", nullable = false)
  private UUID draftId;

  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "actor_id", nullable = false)
  private UUID actorId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "patch_data", nullable = false, columnDefinition = "jsonb")
  private String patchData;

  @Column(name = "reason", length = 120)
  private String reason;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;
}
