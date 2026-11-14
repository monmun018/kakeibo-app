package kakeibo.contexts.notifications.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles read queries for notifications including clamped pagination and unread counts. All
 * queries enforce authenticated user ownership.
 */
@Service
public class NotificationQueryService {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MIN_SIZE = 1;
    private static final int MAX_SIZE = 100;

    private final NotificationRepository repository;

    /**
     * Constructs the query service with repository port.
     *
     * @param repository repository port for notification queries
     */
    public NotificationQueryService(NotificationRepository repository) {
        this.repository = repository;
    }

    /**
     * Lists visible notifications for the authenticated user, clamping pagination bounds.
     *
     * @param query pagination and filter parameters
     * @return page of notification views
     */
    @Transactional(readOnly = true)
    public NotificationPage list(ListNotificationsQuery query) {
        int clampedPage = Math.max(DEFAULT_PAGE, query.page());
        int requestedSize = query.size() <= 0 ? DEFAULT_SIZE : query.size();
        int clampedSize = Math.clamp(requestedSize, MIN_SIZE, MAX_SIZE);
        NotificationFilter filter = query.filter() != null ? query.filter() : NotificationFilter.ALL;
        return repository.list(query.userId(), filter, clampedPage, clampedSize);
    }

    /**
     * Counts unread and non-dismissed notifications for the authenticated user.
     *
     * @param userId the owning user ID
     * @return unread notification count
     */
    @Transactional(readOnly = true)
    public UnreadCount countUnread(UUID userId) {
        return new UnreadCount(repository.countUnread(userId));
    }

    /**
     * Query parameters for listing notifications.
     *
     * @param userId owning user ID
     * @param filter filter mode (ALL, UNREAD, ALERTS)
     * @param page zero-based page index
     * @param size requested page size
     */
    public record ListNotificationsQuery(
            UUID userId, NotificationFilter filter, int page, int size) {}

    /**
     * Unread notification count wrapper.
     *
     * @param count number of unread visible notifications
     */
    public record UnreadCount(long count) {}
}
