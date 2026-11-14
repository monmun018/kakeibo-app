package kakeibo.contexts.notifications.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * In-context Spring application event raised strictly when a notification inbox mutation or
 * projection changes persistent user inbox state.
 *
 * @param userId owning user UUID whose inbox state changed
 * @param resourceId affected notification ID, or {@code null} for bulk operations
 * @param eventId stable identifier for logging and correlation
 * @param occurredAt timestamp of the inbox change
 */
public record NotificationInboxChangedEvent(
        UUID userId, String resourceId, String eventId, OffsetDateTime occurredAt) {}
