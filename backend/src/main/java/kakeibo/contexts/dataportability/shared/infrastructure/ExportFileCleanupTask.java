package kakeibo.contexts.dataportability.shared.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Scheduled task to purge expired export files and import payloads, marking records as EXPIRED. */
@Component
public class ExportFileCleanupTask {

  private static final Logger log = LoggerFactory.getLogger(ExportFileCleanupTask.class);
  private static final int CLEANUP_BATCH_SIZE = 50;

  private final ExportJobRepository exportJobs;
  private final CsvImportSessionRepository importSessions;
  private final ExportFileStorage fileStorage;

  /** Constructs the cleanup task with repositories and file storage. */
  public ExportFileCleanupTask(
      ExportJobRepository exportJobs,
      CsvImportSessionRepository importSessions,
      ExportFileStorage fileStorage) {
    this.exportJobs = exportJobs;
    this.importSessions = importSessions;
    this.fileStorage = fileStorage;
  }

  /** Hourly scheduled job to purge expired export and import files. */
  @Scheduled(cron = "${kakeibo.export.cleanup-cron:0 0 * * * *}")
  public void purgeExpiredFiles() {
    purgeExpiredExports();
    purgeExpiredImportSessions();
  }

  /** Purges expired export jobs and their generated files. */
  public void purgeExpiredExports() {
    OffsetDateTime now = OffsetDateTime.now();
    List<ExportJob> expiredJobs = exportJobs.findExpiredJobs(now, CLEANUP_BATCH_SIZE);

    if (expiredJobs.isEmpty()) {
      return;
    }

    log.info("Found {} expired export jobs for cleanup", expiredJobs.size());
    for (ExportJob job : expiredJobs) {
      try {
        if (job.filePath() != null) {
          fileStorage.deleteIfExists(job.filePath());
        }
        ExportJob updated = job.markExpired();
        exportJobs.save(updated);
      } catch (Exception ex) {
        log.warn("Failed to clean up expired export job [id={}]", job.id(), ex);
      }
    }
  }

  /** Purges expired CSV import sessions and their uploaded payloads and error reports. */
  public void purgeExpiredImportSessions() {
    OffsetDateTime now = OffsetDateTime.now();
    List<CsvImportSession> expiredSessions =
        importSessions.findExpiredSessions(now, CLEANUP_BATCH_SIZE);

    if (expiredSessions.isEmpty()) {
      return;
    }

    log.info("Found {} expired CSV import sessions for cleanup", expiredSessions.size());
    for (CsvImportSession session : expiredSessions) {
      try {
        // Step 1: Remove persisted raw payload file if present
        if (session.rawPayloadPath() != null) {
          fileStorage.deleteIfExists(session.rawPayloadPath());
        }
        // Step 2: Remove generated error report file if present
        if (session.errorReportPath() != null) {
          fileStorage.deleteIfExists(session.errorReportPath());
        }
        // Step 3: Transition session status to EXPIRED and clear file paths
        CsvImportSession updated = session.markExpired();
        importSessions.save(updated);
      } catch (Exception ex) {
        log.warn("Failed to clean up expired CSV import session [id={}]", session.id(), ex);
      }
    }
  }
}
