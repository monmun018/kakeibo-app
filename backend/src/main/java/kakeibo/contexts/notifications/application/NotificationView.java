package kakeibo.contexts.notifications.application;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;

/**
 * Read-model projection representing an account-scoped notification item.
 *
 * @param id unique notification identifier
 * @param type notification type
 * @param category notification category
 * @param priority urgency priority
 * @param contentParams structured parameters for message formatting
 * @param actionType optional structured action
 * @param actionParams structured parameters for the action resolver
 * @param createdAt timestamp when the notification was created
 * @param readAt timestamp when the notification was marked read, or null if unread
 */
public record NotificationView(
        UUID id,
        NotificationType type,
        NotificationCategory category,
        NotificationPriority priority,
        Map<String, Object> contentParams,
        NotificationActionType actionType,
        Map<String, Object> actionParams,
        OffsetDateTime createdAt,
        OffsetDateTime readAt) {

    /**
     * Normalizes {@code null} parameter maps to empty maps and defensively copies supplied maps to
     * immutable maps.
     */
    public NotificationView {
        contentParams = contentParams != null ? Map.copyOf(contentParams) : Map.of();
        actionParams = actionParams != null ? Map.copyOf(actionParams) : Map.of();
    }

    /**
     * Returns true when this notification has been marked as read.
     *
     * @return true if readAt is present
     */
    public boolean read() {
        return readAt != null;
    }
}
