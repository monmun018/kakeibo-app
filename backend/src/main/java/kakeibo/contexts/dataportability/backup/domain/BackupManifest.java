package kakeibo.contexts.dataportability.backup.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Domain record defining the snapshot manifest schema and entity counts. */
public record BackupManifest(
        String schemaVersion,
        String appVersion,
        OffsetDateTime exportedAt,
        UUID userId,
        int accountCount,
        int categoryCount,
        int transactionCount,
        int budgetCount,
        String checksumSha256) {

    /** Validates manifest constraints upon construction. */
    public BackupManifest {
        if (schemaVersion == null || schemaVersion.isBlank()) {
            throw new IllegalArgumentException("Schema version is required");
        }
        if (exportedAt == null) {
            throw new IllegalArgumentException("Export timestamp is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required");
        }
        if (accountCount < 0 || categoryCount < 0 || transactionCount < 0 || budgetCount < 0) {
            throw new IllegalArgumentException("Entity counts cannot be negative");
        }
    }

    /** Total number of core entities encapsulated in this backup. */
    public int totalEntities() {
        return accountCount + categoryCount + transactionCount + budgetCount;
    }
}
