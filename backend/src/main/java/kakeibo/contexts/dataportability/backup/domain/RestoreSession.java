package kakeibo.contexts.dataportability.backup.domain;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Aggregate root tracking the uploaded backup archive validation, strategy selection, and commit.
 */
public record RestoreSession(
        UUID id,
        UUID userId,
        RestoreStrategy strategy,
        RestoreStatus status,
        String manifestJson,
        String previewJson,
        String filePath,
        Map<String, String> cleanupSourceDocumentVersions,
        String errorMessage,
        OffsetDateTime createdAt,
        OffsetDateTime completedAt,
        OffsetDateTime expiresAt) {

    /**
     * Enforces core invariants for persisted restore sessions and normalizes cleanup metadata.
     *
     * <p>Null {@code cleanupSourceDocumentVersions} defaults to an empty map; non-null maps are
     * defensively copied into an unmodifiable map.
     */
    public RestoreSession {
        if (id == null) {
            throw new IllegalArgumentException("Session ID is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required");
        }
        if (status == null) {
            throw new IllegalArgumentException("Restore status is required");
        }
        if (manifestJson == null || manifestJson.isBlank()) {
            throw new IllegalArgumentException("Manifest JSON is required");
        }
        cleanupSourceDocumentVersions =
                cleanupSourceDocumentVersions == null
                        ? Map.of()
                        : Map.copyOf(cleanupSourceDocumentVersions);
    }

    /** Constructs a restore session without pending source cleanup metadata. */
    public RestoreSession(
            UUID id,
            UUID userId,
            RestoreStrategy strategy,
            RestoreStatus status,
            String manifestJson,
            String previewJson,
            String filePath,
            String errorMessage,
            OffsetDateTime createdAt,
            OffsetDateTime completedAt,
            OffsetDateTime expiresAt) {
        this(
                id,
                userId,
                strategy,
                status,
                manifestJson,
                previewJson,
                filePath,
                Map.of(),
                errorMessage,
                createdAt,
                completedAt,
                expiresAt);
    }

    /** Marks the restore session as COMMITTED with applied strategy and completion timestamp. */
    public RestoreSession markCommitted(RestoreStrategy strategy, OffsetDateTime completedAt) {
        return new RestoreSession(
                id,
                userId,
                strategy,
                RestoreStatus.COMMITTED,
                manifestJson,
                previewJson,
                filePath,
                cleanupSourceDocumentVersions,
                null,
                createdAt,
                completedAt,
                expiresAt);
    }

    /** Marks a committed clean restore as awaiting durable source-registry cleanup. */
    public RestoreSession markCleanupPending(
            RestoreStrategy strategy, Map<String, String> sourceDocumentVersions) {
        return new RestoreSession(
                id,
                userId,
                strategy,
                RestoreStatus.CLEANUP_PENDING,
                manifestJson,
                previewJson,
                filePath,
                sourceDocumentVersions,
                null,
                createdAt,
                null,
                expiresAt);
    }

    /** Marks the restore session as FAILED with error explanation. */
    public RestoreSession markFailed(String errorMessage, OffsetDateTime completedAt) {
        return new RestoreSession(
                id,
                userId,
                strategy,
                RestoreStatus.FAILED,
                manifestJson,
                previewJson,
                filePath,
                cleanupSourceDocumentVersions,
                errorMessage,
                createdAt,
                completedAt,
                expiresAt);
    }

    /** Marks the session as EXPIRED and clears references to the temporary backup file. */
    public RestoreSession markExpired() {
        return new RestoreSession(
                id,
                userId,
                strategy,
                RestoreStatus.EXPIRED,
                manifestJson,
                previewJson,
                null,
                Map.of(),
                errorMessage,
                createdAt,
                completedAt,
                expiresAt);
    }
}
