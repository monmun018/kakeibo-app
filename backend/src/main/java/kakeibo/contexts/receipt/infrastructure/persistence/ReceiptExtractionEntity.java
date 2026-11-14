package kakeibo.contexts.receipt.infrastructure.persistence;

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

/** JPA entity mapped to the receipt_extractions table. */
@Entity
@Table(name = "receipt_extractions")
@Getter
@Setter
@NoArgsConstructor
public class ReceiptExtractionEntity {

    @Id private UUID id;

    @Column(name = "run_id", nullable = false, unique = true)
    private UUID runId;

    @Column(name = "receipt_id", nullable = false)
    private UUID receiptId;

    @Column(name = "schema_version", nullable = false, length = 16)
    private String schemaVersion = "1.0";

    @Column(name = "engine_name", nullable = false, length = 64)
    private String engineName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "structured_data", nullable = false, columnDefinition = "jsonb")
    private String structuredData = "{}";

    @Column(name = "raw_text")
    private String rawText;

    @Column(name = "raw_artifact_ref", length = 500)
    private String rawArtifactRef;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
