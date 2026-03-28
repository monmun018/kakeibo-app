package com.example.kakeibo.contexts.transactions.infrastructure.events;

import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LedgerOutboxPublisherJob {
    private static final String ROUTING_PREFIX = "ledger.";

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final LedgerRabbitProperties properties;
    private final Clock clock;
    private final Counter publishedCounter;
    private final Counter failedCounter;
    private final AtomicLong publishablePendingGauge = new AtomicLong(0L);
    private final AtomicLong oldestPendingSecondsGauge = new AtomicLong(0L);

    @Autowired
    public LedgerOutboxPublisherJob(
            OutboxEventRepository outboxEventRepository,
            RabbitTemplate rabbitTemplate,
            LedgerRabbitProperties properties,
            MeterRegistry meterRegistry) {
        this(outboxEventRepository, rabbitTemplate, properties, meterRegistry, Clock.systemUTC());
    }

    LedgerOutboxPublisherJob(
            OutboxEventRepository outboxEventRepository,
            RabbitTemplate rabbitTemplate,
            LedgerRabbitProperties properties,
            MeterRegistry meterRegistry,
            Clock clock) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
        this.clock = clock;
        this.publishedCounter = Counter.builder("kakeibo_outbox_publish_total")
                .tag("result", "published")
                .register(meterRegistry);
        this.failedCounter = Counter.builder("kakeibo_outbox_publish_total")
                .tag("result", "failed")
                .register(meterRegistry);
        Gauge.builder("kakeibo_outbox_pending_count", publishablePendingGauge, AtomicLong::get)
                .register(meterRegistry);
        Gauge.builder("kakeibo_outbox_oldest_pending_seconds", oldestPendingSecondsGauge, AtomicLong::get)
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${app.ledger.events.outbox-poll-ms:2000}")
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEventEntity> events = outboxEventRepository.findPublishableByRoutingKeyPrefix(ROUTING_PREFIX, properties.maxRetries(), 100);
        for (OutboxEventEntity event : events) {
            try {
                rabbitTemplate.convertAndSend(properties.exchange(), event.getRoutingKey(), event.getPayloadJson());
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
        refreshBacklogGauges();
    }

    private void refreshBacklogGauges() {
        long pending = outboxEventRepository.countPublishableByRoutingKeyPrefix(ROUTING_PREFIX, properties.maxRetries());
        publishablePendingGauge.set(pending);
        OffsetDateTime oldest = outboxEventRepository.findOldestPublishableCreatedAtByRoutingKeyPrefix(ROUTING_PREFIX, properties.maxRetries())
                .orElse(null);
        if (pending == 0 || oldest == null) {
            oldestPendingSecondsGauge.set(0L);
            return;
        }
        long ageSeconds = Duration.between(oldest.toInstant(), clock.instant()).toSeconds();
        oldestPendingSecondsGauge.set(Math.max(ageSeconds, 0L));
    }
}
