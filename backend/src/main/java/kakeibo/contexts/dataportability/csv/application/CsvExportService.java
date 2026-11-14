package kakeibo.contexts.dataportability.csv.application;

import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Application service orchestrating CSV and XLSX transaction export job creation and downloads. */
@Service
public class CsvExportService {

    private static final int DEFAULT_TTL_HOURS = 24;
    private final ExportJobRepository exportJobs;
    private final ExportFileStorage fileStorage;
    private final ObjectMapper objectMapper;

    /** Constructs the CSV export application boundary. */
    public CsvExportService(
            ExportJobRepository exportJobs, ExportFileStorage fileStorage, ObjectMapper objectMapper) {
        this.exportJobs = exportJobs;
        this.fileStorage = fileStorage;
        this.objectMapper = objectMapper;
    }

    /**
     * Registers a new queued export job for asynchronous processing.
     *
     * @param userId the requesting user ID
     * @param filter the transaction export filter parameters
     * @return the newly created ExportJob in QUEUED status
     */
    @Transactional
    public ExportJob createExportJob(UUID userId, TransactionExportFilter filter) {
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(DEFAULT_TTL_HOURS);

        String filtersJson = serializeFilters(filter);
        ExportFormat format = filter.format() != null ? filter.format() : ExportFormat.CSV;
        ExportScope scope = filter.scope() != null ? filter.scope() : ExportScope.FILTERED;

        ExportJob job =
                new ExportJob(
                        UuidGenerator.nextUuid(),
                        userId,
                        ExportType.TRANSACTIONS,
                        format,
                        scope,
                        filtersJson,
                        ExportStatus.QUEUED,
                        null,
                        0L,
                        0,
                        null,
                        null,
                        null,
                        expiresAt,
                        now);

        return exportJobs.save(job);
    }

    /** Retrieves an export job owned by the given user. */
    @Transactional(readOnly = true)
    public Optional<ExportJob> getJob(UUID userId, UUID jobId) {
        return exportJobs.findByIdAndUserId(jobId, userId);
    }

    /** Lists the most recent export jobs for the given user. */
    @Transactional(readOnly = true)
    public List<ExportJob> listRecentJobs(UUID userId, int limit) {
        int boundedLimit = Math.max(1, Math.min(limit, 50));
        return exportJobs.findByUserId(userId, boundedLimit);
    }

    /** Opens an input stream for downloading a completed export file. */
    @Transactional(readOnly = true)
    public DownloadResult downloadJob(UUID userId, UUID jobId) throws IOException {
        ExportJob job =
                exportJobs
                        .findByIdAndUserId(jobId, userId)
                        .orElseThrow(() -> new IllegalArgumentException("Export job not found: " + jobId));

        if (job.status() != ExportStatus.COMPLETED) {
            throw new IllegalStateException(
                    "Export job is not ready for download. Current status: " + job.status());
        }

        if (job.filePath() == null) {
            throw new IllegalStateException("Export job completed but file path is missing: " + jobId);
        }

        InputStream inputStream = fileStorage.openInputStream(job.filePath());
        String filename = "transactions_" + jobId + job.format().extension();
        return new DownloadResult(inputStream, filename, job.format().mediaType(), job.fileSizeBytes());
    }

    private String serializeFilters(TransactionExportFilter filter) {
        try {
            return objectMapper.writeValueAsString(filter);
        } catch (JacksonException ex) {
            return "{}";
        }
    }

    /** Carries data needed to stream a file download to the HTTP client. */
    public record DownloadResult(
            InputStream inputStream, String filename, String mediaType, Long fileSizeBytes) {}
}
