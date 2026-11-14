package kakeibo.contexts.dataportability.shared.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Aggregate root tracking the asynchronous execution lifecycle of an export job. */
public record ExportJob(
        UUID id,
        UUID userId,
        ExportType exportType,
        ExportFormat format,
        ExportScope scope,
        String filtersJson,
        ExportStatus status,
        String filePath,
        Long fileSizeBytes,
        Integer rowCount,
        String errorMessage,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt,
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt) {

    /** Enforces required invariants for every persisted export job. */
    public ExportJob {
        if (id == null) {
            throw new IllegalArgumentException("Export job id is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("Export job user id is required");
        }
        if (exportType == null) {
            throw new IllegalArgumentException("Export type is required");
        }
        if (format == null) {
            throw new IllegalArgumentException("Export format is required");
        }
        if (status == null) {
            throw new IllegalArgumentException("Export status is required");
        }
        if (expiresAt == null) {
            throw new IllegalArgumentException("Expiration timestamp is required");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("Creation timestamp is required");
        }
    }

    /** Transitions the job to PROCESSING state when acquired by a background worker. */
    public ExportJob markProcessing(OffsetDateTime startedAtTime) {
        return new ExportJob(
                id,
                userId,
                exportType,
                format,
                scope,
                filtersJson,
                ExportStatus.PROCESSING,
                filePath,
                fileSizeBytes,
                rowCount,
                errorMessage,
                startedAtTime,
                completedAt,
                expiresAt,
                createdAt);
    }

    /** Transitions the job to COMPLETED state with generated file details. */
    public ExportJob markCompleted(
            String generatedFilePath, long sizeBytes, int totalRows, OffsetDateTime completionTime) {
        return new ExportJob(
                id,
                userId,
                exportType,
                format,
                scope,
                filtersJson,
                ExportStatus.COMPLETED,
                generatedFilePath,
                sizeBytes,
                totalRows,
                null,
                startedAt,
                completionTime,
                expiresAt,
                createdAt);
    }

    /** Transitions the job to FAILED state with error diagnostics. */
    public ExportJob markFailed(String message, OffsetDateTime failureTime) {
        return new ExportJob(
                id,
                userId,
                exportType,
                format,
                scope,
                filtersJson,
                ExportStatus.FAILED,
                filePath,
                fileSizeBytes,
                rowCount,
                message,
                startedAt,
                failureTime,
                expiresAt,
                createdAt);
    }

    /** Transitions the job to EXPIRED state when cleaned up. */
    public ExportJob markExpired() {
        return new ExportJob(
                id,
                userId,
                exportType,
                format,
                scope,
                filtersJson,
                ExportStatus.EXPIRED,
                null,
                0L,
                rowCount,
                errorMessage,
                startedAt,
                completedAt,
                expiresAt,
                createdAt);
    }
}
