package kakeibo.contexts.dataportability.csv.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Aggregate root tracking the uploaded CSV file review, mapping, and commit lifecycle. */
public record CsvImportSession(
        UUID id,
        UUID userId,
        String originalFilename,
        String fileSha256,
        String detectedEncoding,
        char detectedDelimiter,
        String columnMappingJson,
        String previewRowsJson,
        String rawPayloadPath,
        int totalRows,
        Integer validRows,
        Integer errorRows,
        UnmatchedFieldStrategy unmatchedStrategy,
        CsvImportStatus status,
        Integer committedCount,
        Integer skippedCount,
        String errorReportPath,
        UUID targetAccountId,
        UUID targetCategoryId,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt) {

    /**
     * Enforces core invariants for persisted CSV import sessions.
     *
     * <p>Requires non-null {@code id}, {@code userId}, and {@code status}, and a non-blank
     * {@code originalFilename}; raises {@link IllegalArgumentException} otherwise.
     */
    public CsvImportSession {
        if (id == null) {
            throw new IllegalArgumentException("Session ID is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required");
        }
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new IllegalArgumentException("Filename is required");
        }
        if (status == null) {
            throw new IllegalArgumentException("Import status is required");
        }
    }

    /** Updates column mapping, strategy, and fallback defaults. */
    public CsvImportSession withMapping(
            String newMappingJson,
            UnmatchedFieldStrategy newStrategy,
            UUID fallbackAccountId,
            UUID fallbackCategoryId) {
        return new CsvImportSession(
                id,
                userId,
                originalFilename,
                fileSha256,
                detectedEncoding,
                detectedDelimiter,
                newMappingJson,
                previewRowsJson,
                rawPayloadPath,
                totalRows,
                validRows,
                errorRows,
                newStrategy != null ? newStrategy : unmatchedStrategy,
                CsvImportStatus.MAPPED,
                committedCount,
                skippedCount,
                errorReportPath,
                fallbackAccountId != null ? fallbackAccountId : targetAccountId,
                fallbackCategoryId != null ? fallbackCategoryId : targetCategoryId,
                createdAt,
                expiresAt);
    }

    /** Marks the session as COMMITTED with outcome counters and error report path if any. */
    public CsvImportSession markCommitted(
            int committed, int skipped, int valid, int errors, String generatedErrorReportPath) {
        return new CsvImportSession(
                id,
                userId,
                originalFilename,
                fileSha256,
                detectedEncoding,
                detectedDelimiter,
                columnMappingJson,
                previewRowsJson,
                rawPayloadPath,
                totalRows,
                valid,
                errors,
                unmatchedStrategy,
                CsvImportStatus.COMMITTED,
                committed,
                skipped,
                generatedErrorReportPath,
                targetAccountId,
                targetCategoryId,
                createdAt,
                expiresAt);
    }

    /** Marks the session as EXPIRED and clears references to stored files. */
    public CsvImportSession markExpired() {
        return new CsvImportSession(
                id,
                userId,
                originalFilename,
                fileSha256,
                detectedEncoding,
                detectedDelimiter,
                columnMappingJson,
                previewRowsJson,
                null,
                totalRows,
                validRows,
                errorRows,
                unmatchedStrategy,
                CsvImportStatus.EXPIRED,
                committedCount,
                skippedCount,
                null,
                targetAccountId,
                targetCategoryId,
                createdAt,
                expiresAt);
    }
}
