package com.example.kakeibo.contexts.transactions.infrastructure.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

@ExtendWith(MockitoExtension.class)
class LedgerOutboxPublisherJobMetricsTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private RabbitTemplate rabbitTemplate;

    @Test
    void recordsPublishResultCountersAndBacklogGauges() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-03-08T10:00:00Z"), ZoneOffset.UTC);
        LedgerRabbitProperties properties = new LedgerRabbitProperties(
                "kakeibo.ledger.events",
                "q.transactions",
                "q.balances",
                2000L,
                25);
        LedgerOutboxPublisherJob job = new LedgerOutboxPublisherJob(
                outboxEventRepository,
                rabbitTemplate,
                properties,
                registry,
                fixedClock);

        OutboxEventEntity successEvent = outboxEvent(UUID.randomUUID(), "ledger.entry.recorded", "ledger.recorded");
        OutboxEventEntity failedEvent = outboxEvent(UUID.randomUUID(), "ledger.entry.updated", "ledger.updated");
        when(outboxEventRepository.findPublishableByRoutingKeyPrefix("ledger.", 25, 100)).thenReturn(List.of(successEvent, failedEvent));
        doAnswer(invocation -> {
            String routingKey = invocation.getArgument(1);
            if ("ledger.updated".equals(routingKey)) {
                throw new RuntimeException("Broker down");
            }
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), anyString());

        when(outboxEventRepository.countPublishableByRoutingKeyPrefix("ledger.", 25)).thenReturn(2L);
        when(outboxEventRepository.findOldestPublishableCreatedAtByRoutingKeyPrefix("ledger.", 25))
                .thenReturn(java.util.Optional.of(OffsetDateTime.of(2026, 3, 8, 9, 59, 0, 0, ZoneOffset.UTC)));

        job.publishPendingEvents();

        assertThat(successEvent.getStatus()).isEqualTo("PUBLISHED");
        assertThat(failedEvent.getStatus()).isEqualTo("FAILED");
        assertThat(failedEvent.getRetryCount()).isEqualTo(1);
        verify(outboxEventRepository, times(2)).save(org.mockito.ArgumentMatchers.any(OutboxEventEntity.class));

        assertThat(registry.get("kakeibo_outbox_publish_total")
                .tag("result", "published")
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(registry.get("kakeibo_outbox_publish_total")
                .tag("result", "failed")
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(registry.get("kakeibo_outbox_pending_count").gauge().value()).isEqualTo(2.0);
        assertThat(registry.get("kakeibo_outbox_oldest_pending_seconds").gauge().value()).isEqualTo(60.0);
    }

    private OutboxEventEntity outboxEvent(UUID id, String type, String routingKey) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setEventId(id);
        entity.setEventType(type);
        entity.setEventVersion(1);
        entity.setRoutingKey(routingKey);
        entity.setAggregateId(UUID.randomUUID());
        entity.setUserId(UUID.randomUUID());
        entity.setPayloadJson("{\"ok\":true}");
        entity.setStatus("PENDING");
        entity.setRetryCount(0);
        entity.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return entity;
    }
}
