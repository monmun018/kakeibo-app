package kakeibo.contexts.receipt.infrastructure.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduled publisher job that delivers pending receipt OCR processing events from the outbox.
 *
 * <p>Restricted strictly to the {@code receipt.ocr.} routing key prefix to avoid racing with the
 * shared domain-event publisher.
 */
@Component
public class ReceiptOcrOutboxPublisherJob {

    private static final String ROUTING_PREFIX = "receipt.ocr.";
    private static final int BATCH_SIZE = 100;

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ReceiptOcrProperties properties;
    private final Counter publishedCounter;
    private final Counter failedCounter;
    private final AtomicLong publishablePendingGauge = new AtomicLong(0L);

    /**
     * Constructs the receipt OCR outbox publisher job with metrics.
     *
     * @param outboxEventRepository repository for reading and updating outbox events
     * @param rabbitTemplate template used to send AMQP messages to RabbitMQ
     * @param properties receipt OCR configuration properties
     * @param meterRegistry Micrometer registry for publisher metrics
     */
    public ReceiptOcrOutboxPublisherJob(
            OutboxEventRepository outboxEventRepository,
            RabbitTemplate rabbitTemplate,
            ReceiptOcrProperties properties,
            MeterRegistry meterRegistry) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
        this.publishedCounter =
                Counter.builder("kakeibo_outbox_publish_total")
                        .tag("publisher", "receipt-ocr")
                        .tag("result", "published")
                        .register(meterRegistry);
        this.failedCounter =
                Counter.builder("kakeibo_outbox_publish_total")
                        .tag("publisher", "receipt-ocr")
                        .tag("result", "failed")
                        .register(meterRegistry);
        Gauge.builder("kakeibo_outbox_pending_count", publishablePendingGauge, AtomicLong::get)
                .tag("publisher", "receipt-ocr")
                .register(meterRegistry);
    }

    /**
     * Polls and publishes publishable receipt OCR events from the outbox.
     *
     * <p>Structured execution flow:
     *
     * <ol>
     *   <li>Step 1: Query publishable events matching the {@code receipt.ocr.} prefix.
     *   <li>Step 2: Send each payload to the receipt OCR exchange and update event status.
     *   <li>Step 3: Update the pending events gauge for observability.
     * </ol>
     */
    @Scheduled(fixedDelayString = "${receipt.ocr.outbox-poll-ms:2000}")
    @Transactional
    public void publishPendingEvents() {
        // Step 1: Query publishable events strictly under the receipt.ocr. prefix
        List<OutboxEventEntity> events =
                outboxEventRepository.findPublishableByRoutingKeyPrefix(
                        ROUTING_PREFIX, properties.getOutboxMaxRetries(), BATCH_SIZE);

        // Step 2: Publish each event independently and update status
        for (OutboxEventEntity event : events) {
            try {
                rabbitTemplate.convertAndSend(
                        properties.getExchange(), event.getRoutingKey(), event.getPayloadJson());
                event.setStatus("PUBLISHED");
                event.setPublishedAt(OffsetDateTime.now());
                publishedCounter.increment();
            } catch (Exception ex) {
                event.setStatus("FAILED");
                event.setRetryCount(event.getRetryCount() + 1);
                failedCounter.increment();
            }
            event.setUpdatedAt(OffsetDateTime.now());
            outboxEventRepository.save(event);
        }

        // Step 3: Refresh the pending gauge count
        publishablePendingGauge.set(
                outboxEventRepository.countPublishableByRoutingKeyPrefix(
                        ROUTING_PREFIX, properties.getOutboxMaxRetries()));
    }
}
