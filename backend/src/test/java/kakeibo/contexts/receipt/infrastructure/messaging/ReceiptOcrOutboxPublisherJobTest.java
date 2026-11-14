package kakeibo.contexts.receipt.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class ReceiptOcrOutboxPublisherJobTest {

    private OutboxEventRepository events;
    private RabbitTemplate rabbit;
    private ReceiptOcrProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private ReceiptOcrOutboxPublisherJob publisher;

    @BeforeEach
    void setUp() {
        events = mock(OutboxEventRepository.class);
        rabbit = mock(RabbitTemplate.class);
        properties = new ReceiptOcrProperties();
        meterRegistry = new SimpleMeterRegistry();
        publisher = new ReceiptOcrOutboxPublisherJob(events, rabbit, properties, meterRegistry);
    }

    @Test
    void receiptWorkerPublisherDoesNotClaimReceiptReviewFacts() {
        publisher.publishPendingEvents();

        verify(events).findPublishableByRoutingKeyPrefix("receipt.ocr.", 25, 100);
        verify(events, never()).findPublishableByRoutingKeyPrefix(eq("receipt."), anyInt(), anyInt());
    }

    @Test
    void publishesReceiptOcrEventsAndUpdatesStatus() {
        OutboxEventEntity event = event("receipt.ocr.process", "{\"jobId\":\"123\"}");
        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.ocr."), anyInt(), anyInt()))
                .thenReturn(List.of(event));

        publisher.publishPendingEvents();

        verify(rabbit)
                .convertAndSend("kakeibo.receipt.ocr", "receipt.ocr.process", event.getPayloadJson());
        verify(events).save(event);
        assertThat(event.getStatus()).isEqualTo("PUBLISHED");
        assertThat(event.getPublishedAt()).isNotNull();
    }

    @Test
    void marksEventFailedOnAmqpException() {
        OutboxEventEntity event = event("receipt.ocr.process", "{\"jobId\":\"123\"}");
        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.ocr."), anyInt(), anyInt()))
                .thenReturn(List.of(event));
        doThrow(new AmqpException("Broker unavailable"))
                .when(rabbit)
                .convertAndSend(anyString(), anyString(), anyString());

        publisher.publishPendingEvents();

        verify(events).save(event);
        assertThat(event.getStatus()).isEqualTo("FAILED");
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getPublishedAt()).isNull();
    }

    private static OutboxEventEntity event(String routingKey, String payloadJson) {
        OutboxEventEntity event = new OutboxEventEntity();
        event.setEventId(UUID.randomUUID());
        event.setEventType("receipt.ocr.requested");
        event.setEventVersion(1);
        event.setRoutingKey(routingKey);
        event.setAggregateId(UUID.randomUUID());
        event.setUserId(UUID.randomUUID());
        event.setPayloadJson(payloadJson);
        event.setStatus("PENDING");
        event.setRetryCount(0);
        event.setCreatedAt(OffsetDateTime.now());
        event.setUpdatedAt(OffsetDateTime.now());
        return event;
    }
}
