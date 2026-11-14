package kakeibo.contexts.notifications.infrastructure.maintenance;

import kakeibo.contexts.notifications.application.NotificationRetentionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Scheduled maintenance job that periodically purges expired notification records. */
@Component
public class NotificationRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetentionJob.class);

    private final NotificationRetentionService retentionService;

    /**
     * Constructs the retention job with the retention service.
     *
     * @param retentionService service performing bounded deletion of expired notifications
     */
    public NotificationRetentionJob(NotificationRetentionService retentionService) {
        this.retentionService = retentionService;
    }

    /**
     * Scheduled retention job that purges expired notifications via {@link
     * NotificationRetentionService}, logging any cleanup failure without propagating exceptions out
     * of the scheduler invocation.
     */
    @Scheduled(cron = "${app.notifications.cleanup-cron:0 15 3 * * *}")
    public void purgeExpiredNotifications() {
        try {
            int deleted = retentionService.purgeExpired();
            log.info("Notification retention cleanup completed, deleted {} expired records", deleted);
        } catch (Exception ex) {
            log.error("Failed to run notification retention cleanup", ex);
        }
    }
}
