package kakeibo.contexts.notifications.application;

import java.util.UUID;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service responsible for idempotently projecting notification events into durable
 * storage.
 */
@Service
public class NotificationProjectionService {

    private final NotificationRepository repository;
    private final UuidGenerator uuidGenerator;

    /**
     * Constructs the projection service with the required repository and UUID generator.
     *
     * @param repository durable notification repository port
     * @param uuidGenerator generator for time-ordered UUIDv7 identifiers
     */
    public NotificationProjectionService(
            NotificationRepository repository, UuidGenerator uuidGenerator) {
        this.repository = repository;
        this.uuidGenerator = uuidGenerator;
    }

    /**
     * Projects a notification event into the inbox, deduplicating on (user_id, deduplication_key).
     *
     * @param projection notification event payload to project
     * @return CREATED if newly inserted, or ALREADY_PROJECTED if duplicate
     */
    @Transactional
    public ProjectionResult project(NotificationProjection projection) {
        // Step 1: Assign a new UUIDv7 identifier for the potential row
        UUID notificationId = uuidGenerator.generate();

        // Step 2: Attempt insert-on-conflict DO NOTHING at the repository boundary
        boolean inserted = repository.insertIfAbsent(projection, notificationId);

        // Step 3: Return CREATED if inserted, or ALREADY_PROJECTED if suppressed by unique key
        return inserted ? ProjectionResult.CREATED : ProjectionResult.ALREADY_PROJECTED;
    }
}
