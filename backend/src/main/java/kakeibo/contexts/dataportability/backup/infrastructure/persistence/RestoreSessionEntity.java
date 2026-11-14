package kakeibo.contexts.dataportability.backup.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA entity mapping the restore_sessions table. */
@Entity
@Table(name = "restore_sessions")
@Getter
@Setter
public class RestoreSessionEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "strategy", length = 32)
    private String strategy;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "manifest_json", nullable = false, columnDefinition = "jsonb")
    private String manifestJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preview_json", columnDefinition = "jsonb")
    private String previewJson;

    @Column(name = "file_path", length = 500)
    private String filePath;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "cleanup_source_documents", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> cleanupSourceDocumentVersions;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;
}
