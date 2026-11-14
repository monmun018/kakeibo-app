package kakeibo.contexts.dataportability.shared.infrastructure;

import java.io.OutputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter;
import kakeibo.contexts.dataportability.csv.application.TransactionExportFilter;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionWriter;
import kakeibo.contexts.dataportability.csv.infrastructure.XlsxTransactionWriter;
import kakeibo.contexts.dataportability.shared.application.ExportJobCompletionService;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Background worker that continuously polls and processes queued export jobs. */
@Component
public class ExportJobWorker {

    private static final Logger log = LoggerFactory.getLogger(ExportJobWorker.class);
    // Polling cadence in milliseconds for claiming queued export jobs.
    private static final long EXPORT_POLL_DELAY_MILLIS = 2000L;
    private static final int FIRST_PAGE = 0;
    private static final int EXPORT_PAGE_SIZE = 500;

    private final ExportJobRepository exportJobs;
    private final ExportJobCompletionService completionService;
    private final ExportFileStorage fileStorage;
    private final TransactionQueryService transactionQueries;
    private final AccountQueryService accountQueries;
    private final CategoryQueryService categoryQueries;
    private final CsvTransactionWriter csvWriter;
    private final XlsxTransactionWriter xlsxWriter;
    private final JsonBackupWriter backupWriter;
    private final ObjectMapper objectMapper;

    /**
     * Constructs the worker with necessary query services, format writers, and completion service.
     */
    public ExportJobWorker(
            ExportJobRepository exportJobs,
            ExportJobCompletionService completionService,
            ExportFileStorage fileStorage,
            TransactionQueryService transactionQueries,
            AccountQueryService accountQueries,
            CategoryQueryService categoryQueries,
            CsvTransactionWriter csvWriter,
            XlsxTransactionWriter xlsxWriter,
            JsonBackupWriter backupWriter,
            ObjectMapper objectMapper) {
        this.exportJobs = exportJobs;
        this.completionService = completionService;
        this.fileStorage = fileStorage;
        this.transactionQueries = transactionQueries;
        this.accountQueries = accountQueries;
        this.categoryQueries = categoryQueries;
        this.csvWriter = csvWriter;
        this.xlsxWriter = xlsxWriter;
        this.backupWriter = backupWriter;
        this.objectMapper = objectMapper;
    }

    /**
     * Scheduled poller that claims and executes pending export jobs one by one. Uses SKIP LOCKED in
     * repository query to support concurrent workers safely.
     */
    @Scheduled(fixedDelay = EXPORT_POLL_DELAY_MILLIS)
    public void pollAndProcess() {
        Optional<ExportJob> optionalJob = exportJobs.claimNextQueuedJob();
        if (optionalJob.isEmpty()) {
            return;
        }

        ExportJob job = optionalJob.get();
        processSingleJob(job);
    }

    /** Executes the full lifecycle of a single claimed export job. */
    public void processSingleJob(ExportJob job) {
        if (job.status() == ExportStatus.QUEUED) {
            job = job.markProcessing(OffsetDateTime.now());
            exportJobs.save(job);
        }
        log.info(
                "Started processing export job [id={}, type={}, format={}]",
                job.id(),
                job.exportType(),
                job.format());

        try {
            if (job.exportType() == ExportType.TRANSACTIONS) {
                processTransactionExport(job);
            } else if (job.exportType() == ExportType.BACKUP) {
                processBackupExport(job);
            } else {
                throw new UnsupportedOperationException(
                        "Export type not yet implemented: " + job.exportType());
            }
        } catch (Exception ex) {
            log.error("Failed executing export job [id={}]", job.id(), ex);
            completionService.fail(
                    job.id(),
                    ex.getMessage() != null ? ex.getMessage() : "Unknown error",
                    OffsetDateTime.now());
        }
    }

    private void processTransactionExport(ExportJob job) throws Exception {
        // Step 1: Parse filter snapshot
        TransactionExportFilter filter = parseFilters(job.filtersJson());

        // Step 2: Resolve account and category names for human-readable output
        Map<UUID, String> accountsById =
                accountQueries.listByUser(new ListAccountsQuery(job.userId())).stream()
                        .collect(
                                Collectors.toMap(
                                        AccountQueryService.AccountResult::id,
                                        AccountQueryService.AccountResult::name));

        Map<UUID, String> categoriesById =
                categoryQueries.listByUser(new ListCategoriesQuery(job.userId())).stream()
                        .collect(
                                Collectors.toMap(
                                        CategoryQueryService.CategoryResult::id,
                                        CategoryQueryService.CategoryResult::name));

        // Step 3: Build query criteria
        LocalDate fromDate = filter.from();
        LocalDate toDate = filter.to();
        TransactionType txType = normalizeType(filter.type());

        ListTransactionsQuery query =
                new ListTransactionsQuery(
                        job.userId(),
                        fromDate,
                        toDate,
                        filter.accountId(),
                        filter.categoryId(),
                        txType,
                        null,
                        FIRST_PAGE,
                        EXPORT_PAGE_SIZE);

        // Step 4: Resolve target file path and open output stream
        String filename = "transactions" + job.format().extension();
        Path targetPath = fileStorage.resolvePath(job.id(), filename);

        int rowsWritten;
        try (OutputStream outputStream = fileStorage.openOutputStream(targetPath)) {
            if (job.format() == ExportFormat.XLSX) {
                rowsWritten =
                        xlsxWriter.write(query, accountsById, categoriesById, transactionQueries, outputStream);
            } else {
                rowsWritten =
                        csvWriter.write(query, accountsById, categoriesById, transactionQueries, outputStream);
            }
        }

        // Step 5: Mark job as COMPLETED and append completion domain event via completion service
        long fileSizeBytes = fileStorage.getFileSize(targetPath.toString());
        ExportJob completed =
                completionService.complete(
                        job.id(), targetPath.toString(), fileSizeBytes, rowsWritten, OffsetDateTime.now());
        log.info(
                "Export job [id={}] completed: {} rows, {} bytes", job.id(), rowsWritten, fileSizeBytes);
    }

    private void processBackupExport(ExportJob job) throws Exception {
        // Step 1: Resolve target file path and open output stream
        String filename = "kakeibo-backup-" + job.id() + job.format().extension();
        Path targetPath = fileStorage.resolvePath(job.id(), filename);

        // Step 2: Generate backup manifest and write entities
        BackupManifest manifest;
        try (OutputStream outputStream = fileStorage.openOutputStream(targetPath)) {
            manifest = backupWriter.write(job.userId(), outputStream);
        }

        // Step 3: Mark job as COMPLETED and append completion domain event via completion service
        long fileSizeBytes = fileStorage.getFileSize(targetPath.toString());
        ExportJob completed =
                completionService.complete(
                        job.id(),
                        targetPath.toString(),
                        fileSizeBytes,
                        manifest.totalEntities(),
                        OffsetDateTime.now());
        log.info(
                "Backup job [id={}] completed: {} total entities, {} bytes",
                job.id(),
                manifest.totalEntities(),
                fileSizeBytes);
    }

    private TransactionExportFilter parseFilters(String json) {
        if (json == null || json.isBlank()) {
            return new TransactionExportFilter(null, null, null, null, null, null, null);
        }
        try {
            return objectMapper.readValue(json, TransactionExportFilter.class);
        } catch (Exception ex) {
            log.warn("Could not parse filters JSON, falling back to empty filters: {}", json);
            return new TransactionExportFilter(null, null, null, null, null, null, null);
        }
    }

    private TransactionType normalizeType(String raw) {
        if (raw == null || raw.isBlank() || raw.equalsIgnoreCase("all")) {
            return null;
        }
        try {
            return TransactionType.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
