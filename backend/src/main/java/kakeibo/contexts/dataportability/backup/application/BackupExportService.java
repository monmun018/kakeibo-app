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
import kakeibo.platform.security.ReauthAction;
import kakeibo.platform.security.ReauthVerifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Application service orchestrating full backup export job dispatch. */
@Service
public class BackupExportService {

    private static final int DEFAULT_TTL_HOURS = 24;
    private static final String TARGET_CREATE_BACKUP = "export:backup";

    private final ExportJobRepository exportJobs;
    private final ReauthVerifier reauthVerifier;

    /** Constructs the backup export service with step-up re-authentication enforcement. */
    @Autowired
    public BackupExportService(ExportJobRepository exportJobs, ReauthVerifier reauthVerifier) {
        this.exportJobs = exportJobs;
        this.reauthVerifier = reauthVerifier;
    }

    /** Legacy 1-arg constructor for unit tests without step-up verification. */
    BackupExportService(ExportJobRepository exportJobs) {
        this(exportJobs, null);
    }

    /** Enqueues a backup using the test-only constructor without a re-authentication verifier. */
    @Transactional
    ExportJob queueBackup(UUID userId) {
        return queueBackup(userId, null, null, null);
    }

    /**
     * Enqueues an asynchronous full backup export job after consuming a single-use step-up proof.
     */
    @Transactional
    public ExportJob queueBackup(
            UUID userId, UUID familyId, String reauthProof, String correlationId) {
        if (reauthVerifier != null) {
            reauthVerifier.consumeProofOrRequireReauth(
                    userId,
                    familyId,
                    reauthProof,
                    ReauthAction.CREATE_BACKUP_EXPORT,
                    TARGET_CREATE_BACKUP,
                    correlationId);
        }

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
