package kakeibo.contexts.notifications.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import kakeibo.contexts.notifications.infrastructure.maintenance.NotificationRetentionProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Service responsible for purging expired notifications older than the retention threshold. */
@Service
public class NotificationRetentionService {

    private final NotificationRepository repository;
    private final Clock clock;
    private final int retentionDays;
    private final int batchSize;

    /**
     * Constructs the service with explicit retention days and batch size.
     *
     * @param repository notification repository port
     * @param clock time source for cutoff evaluation
     * @param retentionDays number of days to retain notifications
     * @param batchSize maximum records to delete per batch
     */
    public NotificationRetentionService(
            NotificationRepository repository, Clock clock, int retentionDays, int batchSize) {
        this.repository = repository;
        this.clock = clock;
        this.retentionDays = retentionDays;
        this.batchSize = batchSize;
    }

    /**
     * Constructs the service using injected configuration properties.
     *
     * @param repository notification repository port
     * @param clock time source for cutoff evaluation
     * @param properties configured retention parameters
     */
    @Autowired
    public NotificationRetentionService(
            NotificationRepository repository, Clock clock, NotificationRetentionProperties properties) {
        this(repository, clock, properties.getRetentionDays(), properties.getCleanupBatchSize());
    }

    /**
     * Purges all notifications whose creation time is strictly older than (now - retentionDays).
     *
     * @return total count of deleted notification records
     */
    public int purgeExpired() {
        // Step 1: Compute strict cutoff timestamp based on the configured clock
        OffsetDateTime cutoff = OffsetDateTime.now(clock).minusDays(retentionDays);

        // Step 2: Delete expired rows in bounded batches until a partial batch indicates exhaustion
        int totalDeleted = 0;
        int deleted;
        do {
            deleted = repository.deleteCreatedBefore(cutoff, batchSize);
            totalDeleted += deleted;
        } while (deleted == batchSize);

        // Step 3: Return total number of deleted rows
        return totalDeleted;
    }
}
