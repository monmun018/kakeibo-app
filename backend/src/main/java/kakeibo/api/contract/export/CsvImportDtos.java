package kakeibo.api.contract.export;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;

/** Public HTTP DTOs for CSV Import endpoints. */
public class CsvImportDtos {

    /** Response returned upon initial CSV file upload with detected format and sample preview. */
    public record CsvUploadResponse(
            UUID sessionId,
            String detectedEncoding,
            String detectedDelimiter,
            List<String> headers,
            CsvColumnMappingDto suggestedMapping,
            List<List<String>> previewRows,
            int estimatedTotalRows) {}

    /** Column mapping structure exposed via HTTP. */
    public record CsvColumnMappingDto(
            String txnDateColumn,
            String amountColumn,
            String incomeAmountColumn,
            String expenseAmountColumn,
            String typeColumn,
            String accountColumn,
            String toAccountColumn,
            String categoryColumn,
            String counterpartyColumn,
            String noteColumn) {

        public static CsvColumnMappingDto fromDomain(CsvColumnMapping m) {
            if (m == null)
                return new CsvColumnMappingDto(null, null, null, null, null, null, null, null, null, null);
            return new CsvColumnMappingDto(
                    m.txnDateColumn(),
                    m.amountColumn(),
                    m.incomeAmountColumn(),
                    m.expenseAmountColumn(),
                    m.typeColumn(),
                    m.accountColumn(),
                    m.toAccountColumn(),
                    m.categoryColumn(),
                    m.counterpartyColumn(),
                    m.noteColumn());
        }

        public CsvColumnMapping toDomain() {
            return new CsvColumnMapping(
                    txnDateColumn,
                    amountColumn,
                    incomeAmountColumn,
                    expenseAmountColumn,
                    typeColumn,
                    accountColumn,
                    toAccountColumn,
                    categoryColumn,
                    counterpartyColumn,
                    noteColumn);
        }
    }

    /** Request payload to update column mappings and unmatched field strategies. */
    public record UpdateMappingRequest(
            CsvColumnMappingDto mapping,
            String unmatchedStrategy,
            UUID targetAccountId,
            UUID targetCategoryId) {

        public UnmatchedFieldStrategy toStrategy() {
            if (unmatchedStrategy == null || unmatchedStrategy.isBlank()) {
                return UnmatchedFieldStrategy.STRICT;
            }
            try {
                return UnmatchedFieldStrategy.valueOf(unmatchedStrategy.toUpperCase());
            } catch (IllegalArgumentException ex) {
                return UnmatchedFieldStrategy.STRICT;
            }
        }
    }

    /** Response returned after committing valid rows to the Ledger. */
    public record CsvCommitResponse(
            UUID sessionId, int importedCount, int errorCount, boolean errorReportAvailable) {}

    /** Response detail of a CSV import session. */
    public record CsvImportSessionResponse(
            UUID sessionId,
            String originalFilename,
            String detectedEncoding,
            String detectedDelimiter,
            String status,
            int totalRows,
            Integer validRows,
            Integer errorRows,
            Integer committedCount,
            Integer skippedCount,
            boolean hasErrorReport,
            UUID targetAccountId,
            UUID targetCategoryId,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt) {

        public static CsvImportSessionResponse fromDomain(CsvImportSession session) {
            return new CsvImportSessionResponse(
                    session.id(),
                    session.originalFilename(),
                    session.detectedEncoding(),
                    String.valueOf(session.detectedDelimiter()),
                    session.status().name(),
                    session.totalRows(),
                    session.validRows(),
                    session.errorRows(),
                    session.committedCount(),
                    session.skippedCount(),
                    session.errorReportPath() != null && !session.errorReportPath().isBlank(),
                    session.targetAccountId(),
                    session.targetCategoryId(),
                    session.createdAt(),
                    session.expiresAt());
        }
    }

    /** Wrapper for listing past import sessions. */
    public record CsvImportHistoryListResponse(List<CsvImportSessionResponse> items) {}
}
