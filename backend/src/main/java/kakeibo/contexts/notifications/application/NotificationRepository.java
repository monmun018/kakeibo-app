package kakeibo.contexts.notifications.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Repository port for durable notification persistence, query, mutation, and retention. */
public interface NotificationRepository {

    /**
     * Attempts to insert a notification projection if no row exists for the (user_id,
     * deduplication_key) pair.
     *
     * @param projection the notification data to insert
     * @param notificationId the unique identifier to assign if inserted
     * @return true if a new row was inserted; false if deduplicated
     */
    boolean insertIfAbsent(NotificationProjection projection, UUID notificationId);

    /**
     * Lists visible (non-dismissed) notifications for a user based on the given filter and page
     * parameters.
     *
     * @param userId the owning user ID
     * @param filter the filter mode (ALL, UNREAD, ALERTS)
     * @param page zero-based page index
     * @param size page size
     * @return paged notification views
     */
    NotificationPage list(UUID userId, NotificationFilter filter, int page, int size);

    /**
     * Counts unread and non-dismissed notifications for the given user.
     *
     * @param userId the owning user ID
     * @return count of unread visible notifications
     */
    long countUnread(UUID userId);

    /**
     * Marks a single visible notification as read and reports whether state actually changed.
     *
     * <p>The default bridge delegates to two-state {@link #markRead(UUID, UUID, OffsetDateTime)} and
     * therefore returns only {@code CHANGED} or {@code NOT_FOUND}; concrete repository adapters
     * should override this method to distinguish {@code UNCHANGED}.
     *
     * @param userId the owning user ID
     * @param notificationId the notification ID
     * @param now the timestamp to record if not previously read
     * @return {@code CHANGED}, {@code UNCHANGED}, or {@code NOT_FOUND}
     */
    default NotificationMutationStatus markReadWithStatus(
            UUID userId, UUID notificationId, OffsetDateTime now) {
        return markRead(userId, notificationId, now)
                ? NotificationMutationStatus.CHANGED
                : NotificationMutationStatus.NOT_FOUND;
    }

    /**
     * Marks a single visible notification as read, preserving any existing first read_at timestamp.
     *
     * @param userId the owning user ID
     * @param notificationId the notification ID
     * @param now the timestamp to record if not previously read
     * @return true if updated or already read; false if not found, not owned, or dismissed
     */
    boolean markRead(UUID userId, UUID notificationId, OffsetDateTime now);

    /**
     * Marks all visible unread notifications for a user as read.
     *
     * @param userId the owning user ID
     * @param now the timestamp to record for previously unread rows
     * @return count of rows newly marked read
     */
    int markAllRead(UUID userId, OffsetDateTime now);

    /**
     * Soft-dismisses a single notification and reports whether state actually changed.
     *
     * <p>The default bridge delegates to two-state {@link #dismiss(UUID, UUID, OffsetDateTime)} and
     * therefore returns only {@code CHANGED} or {@code NOT_FOUND}; concrete repository adapters
     * should override this method to distinguish {@code UNCHANGED}.
     *
     * @param userId the owning user ID
     * @param notificationId the notification ID
     * @param now the dismissal timestamp to record if not previously dismissed
     * @return {@code CHANGED}, {@code UNCHANGED}, or {@code NOT_FOUND}
     */
    default NotificationMutationStatus dismissWithStatus(
            UUID userId, UUID notificationId, OffsetDateTime now) {
        return dismiss(userId, notificationId, now)
                ? NotificationMutationStatus.CHANGED
                : NotificationMutationStatus.NOT_FOUND;
    }

    /**
     * Soft-dismisses a single notification for the owning user, preserving any existing first
     * dismissed_at timestamp. Repeated dismiss calls by the same owner succeed idempotently.
     *
     * @param userId the owning user ID
     * @param notificationId the notification ID
     * @param now the dismissal timestamp to record if not previously dismissed
     * @return true if updated or already dismissed by the owner; false if not found or not owned
     */
    boolean dismiss(UUID userId, UUID notificationId, OffsetDateTime now);

    /**
     * Soft-dismisses all non-dismissed notifications for a user.
     *
     * @param userId the owning user ID
     * @param now the dismissal timestamp
     * @return count of rows newly dismissed
     */
    int dismissAll(UUID userId, OffsetDateTime now);

    /**
     * Deletes notification rows strictly older than the specified cutoff timestamp, up to the batch
     * limit.
     *
     * @param cutoff strict upper bound (exclusive) for row deletion
     * @param limit maximum number of rows to delete in one batch
     * @return count of deleted rows
     */
    int deleteCreatedBefore(OffsetDateTime cutoff, int limit);
}
