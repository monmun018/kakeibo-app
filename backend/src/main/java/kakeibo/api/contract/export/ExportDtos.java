package kakeibo.api.contract.export;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.application.TransactionExportFilter;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;

/** Public HTTP DTOs for data export endpoints. */
public class ExportDtos {

    /** Request payload to initiate a transaction export job. */
    public record CreateTransactionExportRequest(
            LocalDate from,
            LocalDate to,
            UUID accountId,
            UUID categoryId,
            String type,
            String scope,
            String format) {

        public TransactionExportFilter toFilter() {
            ExportScope exportScope =
                    scope != null && !scope.isBlank()
                            ? ExportScope.valueOf(scope.toUpperCase())
                            : ExportScope.FILTERED;
            ExportFormat exportFormat =
                    format != null && !format.isBlank()
                            ? ExportFormat.valueOf(format.toUpperCase())
                            : ExportFormat.CSV;
            return new TransactionExportFilter(
                    from, to, accountId, categoryId, type, exportScope, exportFormat);
        }
    }

    /** Response representation of an export job's state and metadata. */
    public record ExportJobResponse(
            UUID jobId,
            String exportType,
            String format,
            String scope,
            String status,
            Integer rowCount,
            Long fileSizeBytes,
            String errorMessage,
            OffsetDateTime createdAt,
            OffsetDateTime startedAt,
            OffsetDateTime completedAt,
            OffsetDateTime expiresAt) {

        public static ExportJobResponse fromDomain(ExportJob job) {
            return new ExportJobResponse(
                    job.id(),
                    job.exportType().name(),
                    job.format().name(),
                    job.scope() != null ? job.scope().name() : null,
                    job.status().name(),
                    job.rowCount(),
                    job.fileSizeBytes(),
                    job.errorMessage(),
                    job.createdAt(),
                    job.startedAt(),
                    job.completedAt(),
                    job.expiresAt());
        }
    }

    /** Wrapper for listing a user's recent export jobs. */
    public record ExportJobListResponse(List<ExportJobResponse> items) {}
}
