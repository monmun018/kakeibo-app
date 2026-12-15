package kakeibo.contexts.receipt.infrastructure.messaging;

import java.time.OffsetDateTime;
import java.util.List;
import kakeibo.contexts.receipt.application.ReceiptEventRepository;
import kakeibo.contexts.receipt.application.ReceiptJsonCodec;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Polls unpublished domain events from receipt_events outbox and broadcasts them to the RabbitMQ
 * receipt.events.fanout exchange.
 */
@Component
@ConditionalOnProperty(name = "receipt.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class ReceiptEventOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(ReceiptEventOutboxPublisher.class);
    private final ReceiptEventRepository eventRepo;
    private final RabbitTemplate rabbitTemplate;
    private final ReceiptJsonCodec jsonCodec;

    /** Creates the outbox publisher backed by the event repository and RabbitMQ template. */
    public ReceiptEventOutboxPublisher(
            ReceiptEventRepository eventRepo, RabbitTemplate rabbitTemplate, ReceiptJsonCodec jsonCodec) {
        this.eventRepo = eventRepo;
        this.rabbitTemplate = rabbitTemplate;
        this.jsonCodec = jsonCodec;
    }

    /**
     * Polls pending unpublished events and broadcasts them to the fanout exchange.
     *
     * @return count of successfully published events
     */
    @Scheduled(fixedDelayString = "${receipt.outbox.poll-ms:1000}")
    @Transactional
    public int publishPendingEvents() {
        List<ReceiptEvent> pending = eventRepo.findUnpublishedEvents();
        if (pending.isEmpty()) {
            return 0;
        }

        int publishedCount = 0;
        for (ReceiptEvent event : pending) {
            try {
                rabbitTemplate.convertAndSend(
                        ReceiptOcrRabbitConfig.RECEIPT_EVENTS_FANOUT,
                        "",
                        jsonCodec.write(ReceiptStreamMessage.from(event)));
                event.setPublishedAt(OffsetDateTime.now());
                eventRepo.save(event);
                publishedCount++;
            } catch (Exception e) {
                log.error(
                        "Failed to publish receipt event id={} type={}: {}",
                        event.getId(),
                        event.getEventType(),
                        e.getMessage());
                break;
            }
        }
        return publishedCount;
    }
}
