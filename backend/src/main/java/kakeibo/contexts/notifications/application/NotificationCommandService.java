package kakeibo.contexts.notifications.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles mutation commands for notifications including read marking and dismissal. All mutations
 * enforce authenticated user ownership and use the injected Clock.
 */
@Service
public class NotificationCommandService {

    private final NotificationRepository repository;
    private final Clock clock;

    /**
     * Constructs the command service with repository port and application clock.
     *
     * @param repository repository port for notification persistence
     * @param clock clock for deterministic timestamp generation
     */
    public NotificationCommandService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Marks a single visible notification as read for the authenticated user.
     *
     * @param userId the owning user ID
     * @param notificationId the notification ID
     * @throws NotFoundException if the notification does not exist, is not owned by the user, or is
     *     dismissed
     */
    @Transactional
    public void markRead(UUID userId, UUID notificationId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        boolean updated = repository.markRead(userId, notificationId, now);
        if (!updated) {
            throw new NotFoundException("Notification not found");
        }
    }

    /**
     * Soft-dismisses a single notification for the authenticated user idempotently. Repeated dismiss
     * calls by the same owner succeed while preserving the original dismissal timestamp.
     *
     * @param userId the owning user ID
     * @param notificationId the notification ID
     * @throws NotFoundException if the notification does not exist or is not owned by the user
     */
    @Transactional
    public void dismiss(UUID userId, UUID notificationId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        boolean updated = repository.dismiss(userId, notificationId, now);
        if (!updated) {
            throw new NotFoundException("Notification not found");
        }
    }

    /**
     * Marks all unread, visible notifications as read for the authenticated user.
     *
     * @param userId the owning user ID
     */
    @Transactional
    public void markAllRead(UUID userId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        repository.markAllRead(userId, now);
    }

    /**
     * Soft-dismisses all visible notifications for the authenticated user.
     *
     * @param userId the owning user ID
     */
    @Transactional
    public void dismissAll(UUID userId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        repository.dismissAll(userId, now);
    }
}
