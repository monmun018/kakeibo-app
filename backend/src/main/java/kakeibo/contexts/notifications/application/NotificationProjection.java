package kakeibo.contexts.notifications.application;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;

/**
 * Encapsulates the complete projection fact required to insert or deduplicate a notification row.
 *
 * @param sourceEventId identifier of the originating domain event for traceability
 * @param userId owning user ID
 * @param type notification type
 * @param category notification category
 * @param priority urgency priority
 * @param contentParams structured parameters for message formatting
 * @param actionType optional structured action
 * @param actionParams structured parameters for the action resolver
 * @param deduplicationKey deterministic deduplication key
 * @param createdAt timestamp when the event occurred
 */
public record NotificationProjection(
        UUID sourceEventId,
        UUID userId,
        NotificationType type,
        NotificationCategory category,
        NotificationPriority priority,
        Map<String, Object> contentParams,
        NotificationActionType actionType,
        Map<String, Object> actionParams,
        String deduplicationKey,
        OffsetDateTime createdAt) {

    /**
     * Normalizes {@code null} parameter maps to empty maps and defensively copies supplied maps to
     * immutable maps.
     */
    public NotificationProjection {
        contentParams = contentParams != null ? Map.copyOf(contentParams) : Map.of();
        actionParams = actionParams != null ? Map.copyOf(actionParams) : Map.of();
    }
}
