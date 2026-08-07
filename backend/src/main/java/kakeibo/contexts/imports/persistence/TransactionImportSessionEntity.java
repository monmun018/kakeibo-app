package kakeibo.contexts.imports.persistence;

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
@Table(name = "transaction_import_sessions")
public class TransactionImportSessionEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.AUTO)
  private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "account_id")
  private UUID accountId;

  @Column(name = "parser_version", nullable = false)
  private String parserVersion;

  @Column(name = "profile")
  private String profile;

  @Column(name = "metadata_json", nullable = false, columnDefinition = "TEXT")
  private String metadataJson;

  @Column(name = "items_json", nullable = false, columnDefinition = "TEXT")
  private String itemsJson;

  @Column(name = "warnings_json", nullable = false, columnDefinition = "TEXT")
  private String warningsJson;

  @Column(name = "stats_json", nullable = false, columnDefinition = "TEXT")
  private String statsJson;

  @Column(name = "raw_sha256")
  private String rawSha256;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;

  @Column(name = "expires_at", nullable = false)
  private OffsetDateTime expiresAt;
}
