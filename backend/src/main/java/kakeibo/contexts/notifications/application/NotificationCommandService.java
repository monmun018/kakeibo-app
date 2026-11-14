package kakeibo.contexts.notifications.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles mutation commands for notifications including read marking and dismissal. All mutations
 * enforce authenticated user ownership and emit inbox change events strictly on state transitions.
 */
@Service
public class NotificationCommandService {

    private final NotificationRepository repository;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Constructs the command service with repository port, application clock, and optional Spring
     * event publisher.
     *
     * @param repository repository port for notification persistence
     * @param clock clock for deterministic timestamp generation
     * @param eventPublisher Spring event publisher for post-commit realtime signaling
     */
    @Autowired
    public NotificationCommandService(
            NotificationRepository repository, Clock clock, ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    /** Convenience constructor preserving compatibility for unit tests without event publishing. */
    public NotificationCommandService(NotificationRepository repository, Clock clock) {
        this(repository, clock, null);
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
        NotificationMutationStatus status = repository.markReadWithStatus(userId, notificationId, now);
        if (status == NotificationMutationStatus.NOT_FOUND) {
            throw new NotFoundException("Notification not found");
        }
        if (status == NotificationMutationStatus.CHANGED) {
            publishChanged(userId, notificationId.toString(), now);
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
        NotificationMutationStatus status = repository.dismissWithStatus(userId, notificationId, now);
        if (status == NotificationMutationStatus.NOT_FOUND) {
            throw new NotFoundException("Notification not found");
        }
        if (status == NotificationMutationStatus.CHANGED) {
            publishChanged(userId, notificationId.toString(), now);
        }
    }

    /**
     * Marks all unread, visible notifications as read for the authenticated user. Emits a single
     * signal when at least one row transitions state.
     *
     * @param userId the owning user ID
     */
    @Transactional
    public void markAllRead(UUID userId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int updated = repository.markAllRead(userId, now);
        if (updated > 0) {
            publishChanged(userId, null, now);
        }
    }

    /**
     * Soft-dismisses all visible notifications for the authenticated user. Emits a single signal
     * when at least one row transitions state.
     *
     * @param userId the owning user ID
     */
    @Transactional
    public void dismissAll(UUID userId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int updated = repository.dismissAll(userId, now);
        if (updated > 0) {
            publishChanged(userId, null, now);
        }
    }

    private void publishChanged(UUID userId, String resourceId, OffsetDateTime occurredAt) {
        if (eventPublisher == null) {
            return;
        }
        eventPublisher.publishEvent(
                new NotificationInboxChangedEvent(
                        userId, resourceId, UUID.randomUUID().toString(), occurredAt));
    }
}
