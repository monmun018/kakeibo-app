package kakeibo.contexts.dataportability.csv.infrastructure.persistence;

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

/** JPA entity representing a CSV import session row in the database. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "csv_import_sessions")
public class CsvImportSessionEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "original_filename", nullable = false)
    private String originalFilename;

    @Column(name = "file_sha256", nullable = false, length = 128)
    private String fileSha256;

    @Column(name = "detected_encoding", nullable = false, length = 32)
    private String detectedEncoding;

    @Column(name = "detected_delimiter", nullable = false, length = 1)
    private String detectedDelimiter;

    @Column(name = "preset_id", length = 32)
    private String presetId;

    @Column(name = "preset_schema_version")
    private Integer presetSchemaVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preset_options_json", columnDefinition = "jsonb", nullable = false)
    private String presetOptionsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "column_mapping_json", columnDefinition = "jsonb", nullable = false)
    private String columnMappingJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preview_rows_json", columnDefinition = "jsonb", nullable = false)
    private String previewRowsJson;

    @Column(name = "raw_payload_path", length = 500)
    private String rawPayloadPath;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "valid_rows")
    private Integer validRows;

    @Column(name = "error_rows")
    private Integer errorRows;

    @Column(name = "unmatched_strategy", nullable = false, length = 16)
    private String unmatchedStrategy;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "committed_count")
    private Integer committedCount;

    @Column(name = "skipped_count")
    private Integer skippedCount;

    @Column(name = "filtered_count", nullable = false)
    private int filteredCount;

    @Column(name = "duplicate_count", nullable = false)
    private int duplicateCount;

    @Column(name = "error_report_path", length = 500)
    private String errorReportPath;

    @Column(name = "target_account_id")
    private UUID targetAccountId;

    @Column(name = "target_category_id")
    private UUID targetCategoryId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;
}
