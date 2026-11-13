package kakeibo.api.contract.export;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;

/** DTOs for backup creation, upload validation preview, and restore commit contracts. */
public final class BackupDtos {

    private BackupDtos() {}

    /** Preview information returned after uploading and validating a backup ZIP archive. */
    public record RestorePreviewResponse(
            UUID sessionId,
            String schemaVersion,
            String appVersion,
            OffsetDateTime exportedAt,
            int accountCount,
            int categoryCount,
            int transactionCount,
            int budgetCount,
            String checksumSha256) {}

    /** Request payload specifying the chosen restore strategy. */
    public record CommitRestoreRequest(
            @NotNull(message = "Strategy is required") RestoreStrategy strategy) {}

    /** Execution summary returned upon successful database restoration. */
    public record RestoreCommitResponse(
            int accountsRestored,
            int categoriesRestored,
            int transactionsRestored,
            int budgetsRestored) {}

    /** History summary item representing a restore session. */
    public record RestoreSessionDto(
            UUID id,
            RestoreStrategy strategy,
            RestoreStatus status,
            String manifestJson,
            String previewJson,
            String errorMessage,
            OffsetDateTime createdAt,
            OffsetDateTime completedAt) {}
}
