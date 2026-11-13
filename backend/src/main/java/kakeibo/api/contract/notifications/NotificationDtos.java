package kakeibo.api.contract.notifications;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;

/** DTO contracts for authenticated notification queries and responses. */
public class NotificationDtos {

    /**
     * Response payload representing a visible notification item in the user's inbox.
     *
     * @param id unique notification identifier
     * @param type closed business notification type
     * @param category notification category
     * @param priority notification priority level
     * @param contentParams structured parameters for client-side text interpolation
     * @param actionType optional structured action type
     * @param actionParams structured parameters for client-side action routing
     * @param createdAt creation timestamp
     * @param read whether the notification has been marked as read
     */
    public record NotificationResponse(
            UUID id,
            NotificationType type,
            NotificationCategory category,
            NotificationPriority priority,
            Map<String, Object> contentParams,
            NotificationActionType actionType,
            Map<String, Object> actionParams,
            OffsetDateTime createdAt,
            boolean read) {}

    /**
     * Response payload containing the count of unread visible notifications.
     *
     * @param count count of unread, non-dismissed notifications
     */
    public record UnreadCountResponse(long count) {}
}
