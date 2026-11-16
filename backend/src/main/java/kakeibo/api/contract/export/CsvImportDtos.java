package kakeibo.api.contract.export;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;

/** Public HTTP DTOs for preset-based CSV Import endpoints. */
public class CsvImportDtos {

    /** Lists supported CSV import presets returned by {@code GET /import/csv/presets}. */
    public record CsvPresetListResponse(List<CsvPresetDescriptor> presets) {}

    /** Response returned upon initial CSV file upload with detected preset and preview data. */
    public record CsvUploadResponse(
            UUID sessionId,
            String presetId,
            int schemaVersion,
            String presetLabel,
            String detectedEncoding,
            String detectedDelimiter,
            List<String> headers,
            List<List<String>> previewRows,
            int estimatedTotalRows,
            Map<String, Object> defaultOptions,
            Map<String, Object> presetMetadata) {}

    /** Request payload to configure preset-specific options on a pending CSV import session. */
    public record UpdateSessionConfigRequest(
            Map<String, Object> presetOptions,
            String unmatchedStrategy,
            UUID targetAccountId) {

        public UnmatchedFieldStrategy toStrategy() {
            if (unmatchedStrategy == null || unmatchedStrategy.isBlank()) {
                return UnmatchedFieldStrategy.STRICT;
            }
            try {
                return UnmatchedFieldStrategy.valueOf(unmatchedStrategy.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(
                        "Invalid unmatchedStrategy: " + unmatchedStrategy);
            }
        }
    }

    /** Response returned after committing valid rows to the Ledger. */
    public record CsvCommitResponse(
            UUID sessionId,
            int importedCount,
            int errorCount,
            int filteredCount,
            int duplicateCount,
            boolean errorReportAvailable) {}

    /** Response detail of a CSV import session. */
    public record CsvImportSessionResponse(
            UUID sessionId,
            String originalFilename,
            String presetId,
            Integer schemaVersion,
            String detectedEncoding,
            String detectedDelimiter,
            String status,
            int totalRows,
            Integer validRows,
            Integer errorRows,
            Integer committedCount,
            Integer skippedCount,
            int filteredCount,
            int duplicateCount,
            boolean hasErrorReport,
            UUID targetAccountId,
            UUID targetCategoryId,
            Map<String, Object> presetMetadata,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt) {

        public static CsvImportSessionResponse fromDomain(CsvImportSession session) {
            return fromDomain(session, Map.of());
        }

        public static CsvImportSessionResponse fromDomain(
                CsvImportSession session, Map<String, Object> presetMetadata) {
            return new CsvImportSessionResponse(
                    session.id(),
                    session.originalFilename(),
                    session.presetId(),
                    session.presetSchemaVersion(),
                    session.detectedEncoding(),
                    String.valueOf(session.detectedDelimiter()),
                    session.status().name(),
                    session.totalRows(),
                    session.validRows(),
                    session.errorRows(),
                    session.committedCount(),
                    session.skippedCount(),
                    session.filteredCount(),
                    session.duplicateCount(),
                    session.errorReportPath() != null && !session.errorReportPath().isBlank(),
                    session.targetAccountId(),
                    session.targetCategoryId(),
                    presetMetadata == null ? Map.of() : presetMetadata,
                    session.createdAt(),
                    session.expiresAt());
        }
    }

    /** Wrapper for listing past import sessions. */
    public record CsvImportHistoryListResponse(List<CsvImportSessionResponse> items) {}
}
