package kakeibo.contexts.notifications.infrastructure.maintenance;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** Configuration properties for notification retention and daily cleanup. */
@Component
@ConfigurationProperties(prefix = "app.notifications")
@Validated
public class NotificationRetentionProperties {

    @Min(1)
    private int retentionDays = 90;

    private String cleanupCron = "0 15 3 * * *";

    @Min(1)
    private int cleanupBatchSize = 500;

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }

    public String getCleanupCron() {
        return cleanupCron;
    }

    public void setCleanupCron(String cleanupCron) {
        this.cleanupCron = cleanupCron;
    }

    public int getCleanupBatchSize() {
        return cleanupBatchSize;
    }

    public void setCleanupBatchSize(int cleanupBatchSize) {
        this.cleanupBatchSize = cleanupBatchSize;
    }
}
