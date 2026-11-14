package kakeibo.contexts.dataportability.backup.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Application service orchestrating full backup export job dispatch. */
@Service
public class BackupExportService {

    private static final int DEFAULT_TTL_HOURS = 24;

    private final ExportJobRepository exportJobs;

    /** Constructs the backup export service. */
    public BackupExportService(ExportJobRepository exportJobs) {
        this.exportJobs = exportJobs;
    }

    /**
     * Enqueues an asynchronous full backup export job.
     *
     * @param userId the user requesting the backup
     * @return the created queued ExportJob
     */
    @Transactional
    public ExportJob queueBackup(UUID userId) {
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(DEFAULT_TTL_HOURS);

        ExportJob job =
                new ExportJob(
                        UuidGenerator.nextUuid(),
                        userId,
                        ExportType.BACKUP,
                        ExportFormat.JSON_ZIP,
                        ExportScope.ALL,
                        "{}",
                        ExportStatus.QUEUED,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        expiresAt,
                        now);

        return exportJobs.save(job);
    }
}
