package kakeibo.contexts.imports.mail.infrastructure.messaging;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Publishes only Mail Import rows from the shared outbox, preserving receipt isolation. */
@Component
public class MailImportOutboxPublisherJob {
    private static final Logger log = LoggerFactory.getLogger(MailImportOutboxPublisherJob.class);
    private final OutboxEventRepository events;
    private final RabbitTemplate rabbit;
    private final MailImportMessagingProperties properties;

    public MailImportOutboxPublisherJob(
            OutboxEventRepository events,
            RabbitTemplate rabbit,
            MailImportMessagingProperties properties) {
        this.events = events;
        this.rabbit = rabbit;
        this.properties = properties;
    }

    /** Marks each mailed event independently so a publish crash leaves a recoverable durable row. */
    @Scheduled(fixedDelayString = "${mail-import.messaging.outbox-poll-ms:2000}")
    @Transactional
    public void publishPendingEvents() {
        LinkedHashMap<java.util.UUID, kakeibo.platform.messaging.outbox.OutboxEventEntity> pending =
                new LinkedHashMap<>();
        events
                .findPublishableByRoutingKeyPrefix("mail-import.", properties.getOutboxMaxRetries(), 100)
                .forEach(event -> pending.put(event.getEventId(), event));
        events
                .findPublishableByRoutingKeyPrefix(
                        "ledger.transaction.deleted.", properties.getOutboxMaxRetries(), 100)
                .forEach(event -> pending.put(event.getEventId(), event));
        if (!pending.isEmpty()) {
            log.debug("Publishing {} pending mail import outbox events to RabbitMQ", pending.size());
        }
        pending
                .values()
                .forEach(
                        event -> {
                            try {
                                rabbit.convertAndSend(
                                        properties.getExchange(), event.getRoutingKey(), event.getPayloadJson());
                                event.setStatus("PUBLISHED");
                                event.setPublishedAt(OffsetDateTime.now());
                            } catch (RuntimeException failure) {
                                log.warn(
                                        "Failed to publish mail import outbox event eventId={} routingKey={} error={}",
                                        event.getEventId(),
                                        event.getRoutingKey(),
                                        failure.getMessage());
                                event.setStatus("FAILED");
                                event.setRetryCount(event.getRetryCount() + 1);
                            }
                            event.setUpdatedAt(OffsetDateTime.now());
                            events.save(event);
                        });
    }
}
