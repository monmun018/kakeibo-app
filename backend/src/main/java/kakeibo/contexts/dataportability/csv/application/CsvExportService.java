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
import kakeibo.platform.security.ReauthAction;
import kakeibo.platform.security.ReauthVerifier;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final ReauthVerifier reauthVerifier;

    /** Constructs the CSV export application boundary with step-up re-authentication enforcement. */
    @Autowired
    public CsvExportService(
            ExportJobRepository exportJobs,
            ExportFileStorage fileStorage,
            ObjectMapper objectMapper,
            ReauthVerifier reauthVerifier) {
        this.exportJobs = exportJobs;
        this.fileStorage = fileStorage;
        this.objectMapper = objectMapper;
        this.reauthVerifier = reauthVerifier;
    }

    /** Legacy 3-arg constructor for isolated unit tests without step-up verification. */
    CsvExportService(
            ExportJobRepository exportJobs, ExportFileStorage fileStorage, ObjectMapper objectMapper) {
        this(exportJobs, fileStorage, objectMapper, null);
    }

    /** Registers a new queued export job without re-authentication for legacy unit tests. */
    @Transactional
    public ExportJob createExportJob(UUID userId, TransactionExportFilter filter) {
        return createExportJob(userId, null, filter, null, null);
    }

    /**
     * Registers a new queued export job after consuming a single-use step-up proof bound to the
     * canonical export filter parameters.
     */
    @Transactional
    public ExportJob createExportJob(
            UUID userId,
            UUID familyId,
            TransactionExportFilter filter,
            String reauthProof,
            String correlationId) {
        if (reauthVerifier != null) {
            reauthVerifier.consumeProofOrRequireReauth(
                    userId,
                    familyId,
                    reauthProof,
                    ReauthAction.CREATE_TRANSACTION_EXPORT,
                    canonicalFilterTarget(filter),
                    correlationId);
        }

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

    /** Opens an input stream for downloading a completed export file in legacy unit tests. */
    @Transactional(readOnly = true)
    public DownloadResult downloadJob(UUID userId, UUID jobId) throws IOException {
        return downloadJob(userId, null, jobId, null, null);
    }

    /**
     * Validates job readiness, consumes the step-up proof bound to {@code jobId}, and opens the
     * generated export artifact stream for download.
     */
    @Transactional
    public DownloadResult downloadJob(
            UUID userId, UUID familyId, UUID jobId, String reauthProof, String correlationId)
            throws IOException {
        ExportJob job = loadReadyJob(userId, jobId);

        if (reauthVerifier != null) {
            reauthVerifier.consumeProofOrRequireReauth(
                    userId,
                    familyId,
                    reauthProof,
                    ReauthAction.DOWNLOAD_EXPORT_FILE,
                    "export:job:" + jobId,
                    correlationId);
        }

        InputStream inputStream = fileStorage.openInputStream(job.filePath());
        String filename = "transactions_" + jobId + job.format().extension();
        return new DownloadResult(inputStream, filename, job.format().mediaType(), job.fileSizeBytes());
    }

    /**
     * Returns download metadata headers for {@code HEAD} probes without opening the file stream or
     * consuming any step-up proof.
     */
    @Transactional(readOnly = true)
    public DownloadMetadata inspectDownloadMetadata(UUID userId, UUID jobId) {
        ExportJob job = loadReadyJob(userId, jobId);
        String filename = "transactions_" + jobId + job.format().extension();
        return new DownloadMetadata(filename, job.format().mediaType(), job.fileSizeBytes());
    }

    private ExportJob loadReadyJob(UUID userId, UUID jobId) {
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
        return job;
    }

    private String canonicalFilterTarget(TransactionExportFilter filter) {
        ExportFormat format = filter.format() != null ? filter.format() : ExportFormat.CSV;
        ExportScope scope = filter.scope() != null ? filter.scope() : ExportScope.FILTERED;
        return "export:transactions:"
                + String.join(
                        "|",
                        valueOrDash(filter.from()),
                        valueOrDash(filter.to()),
                        valueOrDash(filter.accountId()),
                        valueOrDash(filter.categoryId()),
                        valueOrDash(filter.type()),
                        scope.name(),
                        format.name());
    }

    private static String valueOrDash(Object value) {
        return value == null ? "-" : value.toString();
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

    /** Metadata returned for {@code HEAD} requests without consuming step-up proofs. */
    public record DownloadMetadata(String filename, String mediaType, Long fileSizeBytes) {}
}
