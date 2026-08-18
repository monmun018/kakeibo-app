package kakeibo.contexts.dataportability.shared.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Scheduled task to purge expired export files and mark jobs as EXPIRED. */
@Component
public class ExportFileCleanupTask {

  private static final Logger log = LoggerFactory.getLogger(ExportFileCleanupTask.class);
  private static final int CLEANUP_BATCH_SIZE = 50;

  private final ExportJobRepository exportJobs;
  private final ExportFileStorage fileStorage;

  /** Constructs the cleanup task. */
  public ExportFileCleanupTask(ExportJobRepository exportJobs, ExportFileStorage fileStorage) {
    this.exportJobs = exportJobs;
    this.fileStorage = fileStorage;
  }

  /** Hourly scheduled job to purge expired export files. */
  @Scheduled(cron = "${kakeibo.export.cleanup-cron:0 0 * * * *}")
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
}
