package kakeibo.contexts.notifications.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service responsible for idempotently projecting notification events into durable
 * storage and raising change events when new rows are inserted.
 */
@Service
public class NotificationProjectionService {

    private final NotificationRepository repository;
    private final UuidGenerator uuidGenerator;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * Constructs the projection service for Spring-managed contexts where clock and event publisher
     * may optionally be omitted by minimal persistence test slices.
     */
    @Autowired
    public NotificationProjectionService(
            NotificationRepository repository,
            UuidGenerator uuidGenerator,
            ObjectProvider<ApplicationEventPublisher> eventPublisherProvider,
            ObjectProvider<Clock> clockProvider) {
        this(
                repository,
                uuidGenerator,
                eventPublisherProvider != null ? eventPublisherProvider.getIfAvailable() : null,
                clockProvider != null ? clockProvider.getIfAvailable(Clock::systemUTC) : Clock.systemUTC());
    }

    /** Constructs the projection service with explicit dependencies for direct unit testing. */
    public NotificationProjectionService(NotificationRepository repository, UuidGenerator uuidGenerator) {
        this(repository, uuidGenerator, (ApplicationEventPublisher) null, Clock.systemUTC());
    }

    /** Constructs the projection service with explicit event publisher and clock dependencies. */
    public NotificationProjectionService(
            NotificationRepository repository,
            UuidGenerator uuidGenerator,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.repository = repository;
        this.uuidGenerator = uuidGenerator;
        this.eventPublisher = eventPublisher;
        this.clock = clock != null ? clock : Clock.systemUTC();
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

        // Step 3: Raise inbox-changed event strictly for newly persisted notifications
        if (inserted && eventPublisher != null) {
            eventPublisher.publishEvent(
                    new NotificationInboxChangedEvent(
                            projection.userId(),
                            notificationId.toString(),
                            projection.sourceEventId() != null
                                    ? projection.sourceEventId().toString()
                                    : notificationId.toString(),
                            OffsetDateTime.now(clock)));
        }

        // Step 4: Return CREATED if inserted, or ALREADY_PROJECTED if suppressed by unique key
        return inserted ? ProjectionResult.CREATED : ProjectionResult.ALREADY_PROJECTED;
    }
}
