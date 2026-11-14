package kakeibo.contexts.notifications.infrastructure.messaging;

import kakeibo.contexts.notifications.application.NotificationProjection;
import kakeibo.contexts.notifications.application.NotificationProjectionService;
import kakeibo.contexts.notifications.application.ProjectionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * Consumes versioned domain events from the shared domain events exchange and projects them
 * idempotently into the durable notification inbox.
 *
 * <p>Delegates mapping and validation to {@link NotificationEventMapper}, applies projection via
 * {@link NotificationProjectionService}, acknowledges duplicate events normally, and allows
 * unexpected persistence errors to escape so RabbitMQ dead-letter and retry policies remain in
 * effect.
 */
@Component
public class NotificationProjectionConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationProjectionConsumer.class);

    private final NotificationEventMapper eventMapper;
    private final NotificationProjectionService projectionService;

    /**
     * Constructs the consumer with the required event mapper and projection service.
     *
     * @param eventMapper mapper converting domain event payloads into notification projections
     * @param projectionService service performing idempotent database insertion
     */
    public NotificationProjectionConsumer(
            NotificationEventMapper eventMapper, NotificationProjectionService projectionService) {
        this.eventMapper = eventMapper;
        this.projectionService = projectionService;
    }

    /**
     * RabbitMQ listener entry point triggered when a domain event arrives on the notification
     * projection queue.
     *
     * @param payloadJson raw JSON message payload
     * @param routingKey AMQP routing key representing the event type
     */
    @RabbitListener(
            queues = "${app.domain-events.notification-queue:kakeibo.notifications.projection}",
            containerFactory = "domainEventsRabbitListenerContainerFactory")
    public void onMessage(
            String payloadJson, @Header(AmqpHeaders.RECEIVED_ROUTING_KEY) String routingKey) {
        consume(routingKey, payloadJson);
    }

    /**
     * Processes a single domain event for the given routing key and JSON payload.
     *
     * <p>Structured execution flow:
     *
     * <ol>
     *   <li>Step 1: Map and validate the incoming domain event into a structured
     *       NotificationProjection.
     *   <li>Step 2: Idempotently project the notification via the application projection service.
     *   <li>Step 3: Log the projection outcome without exposing sensitive payload details.
     * </ol>
     *
     * @param routingKey AMQP routing key
     * @param payloadJson JSON event payload
     * @throws IllegalArgumentException if the routing key is unsupported or payload is malformed
     */
    public void consume(String routingKey, String payloadJson) {
        // Step 1: Map and validate the incoming domain event into a structured NotificationProjection
        NotificationProjection projection = eventMapper.map(routingKey, payloadJson);

        // Step 2: Idempotently project the notification via the application projection service
        ProjectionResult result = projectionService.project(projection);

        // Step 3: Log the projection outcome without exposing sensitive user content
        log.info(
                "Projected notification event: sourceEventId={}, type={}, result={}",
                projection.sourceEventId(),
                projection.type(),
                result);
    }
}
