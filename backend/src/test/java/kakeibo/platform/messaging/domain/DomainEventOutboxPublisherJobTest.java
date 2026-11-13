package kakeibo.platform.messaging.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class DomainEventOutboxPublisherJobTest {

    private OutboxEventRepository events;
    private RabbitTemplate rabbit;
    private DomainEventMessagingProperties properties;
    private DomainEventOutboxPublisherJob publisher;

    @BeforeEach
    void setUp() {
        events = mock(OutboxEventRepository.class);
        rabbit = mock(RabbitTemplate.class);
        properties = new DomainEventMessagingProperties();
        publisher = new DomainEventOutboxPublisherJob(events, rabbit, properties);

        doAnswer(
                        invocation -> {
                            CorrelationData cd = invocation.getArgument(3);
                            if (cd != null) {
                                cd.getFuture().complete(new CorrelationData.Confirm(true, null));
                            }
                            return null;
                        })
                .when(rabbit)
                .convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));
    }

    @Test
    void publishesOnlyApprovedDomainFactsToTheDomainExchange() {
        OutboxEventEntity budgetImpact = event("ledger.budget-impact.changed.v1", "{\"txId\":\"1\"}");
        OutboxEventEntity receiptReview = event("receipt.review.ready.v1", "{\"receiptId\":\"2\"}");
        OutboxEventEntity mailCandidate = event("mail.candidate.ready.v1", "{\"candidateId\":\"3\"}");
        OutboxEventEntity exportJob = event("export.job.completed.v1", "{\"jobId\":\"4\"}");
        OutboxEventEntity budgetThreshold = event("budget.threshold.reached.v1", "{\"threshold\":80}");

        when(events.findPublishableByRoutingKeyPrefix(eq("ledger.budget-impact."), eq(25), eq(100)))
                .thenReturn(List.of(budgetImpact));
        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.review."), eq(25), eq(100)))
                .thenReturn(List.of(receiptReview));
        when(events.findPublishableByRoutingKeyPrefix(eq("mail.candidate."), eq(25), eq(100)))
                .thenReturn(List.of(mailCandidate));
        when(events.findPublishableByRoutingKeyPrefix(eq("export.job."), eq(25), eq(100)))
                .thenReturn(List.of(exportJob));
        when(events.findPublishableByRoutingKeyPrefix(eq("budget.threshold."), eq(25), eq(100)))
                .thenReturn(List.of(budgetThreshold));

        publisher.publishPendingEvents();

        verify(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("ledger.budget-impact.changed.v1"),
                        eq(budgetImpact.getPayloadJson()),
                        any(CorrelationData.class));
        verify(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("receipt.review.ready.v1"),
                        eq(receiptReview.getPayloadJson()),
                        any(CorrelationData.class));
        verify(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("mail.candidate.ready.v1"),
                        eq(mailCandidate.getPayloadJson()),
                        any(CorrelationData.class));
        verify(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("export.job.completed.v1"),
                        eq(exportJob.getPayloadJson()),
                        any(CorrelationData.class));
        verify(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("budget.threshold.reached.v1"),
                        eq(budgetThreshold.getPayloadJson()),
                        any(CorrelationData.class));
        verify(rabbit, never())
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("receipt.ocr.job.queued.v1"),
                        anyString(),
                        any(CorrelationData.class));
        verify(rabbit, never())
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("mail-import.run.process"),
                        anyString(),
                        any(CorrelationData.class));

        assertThat(budgetImpact.getStatus()).isEqualTo("PUBLISHED");
        assertThat(receiptReview.getStatus()).isEqualTo("PUBLISHED");
        assertThat(mailCandidate.getStatus()).isEqualTo("PUBLISHED");
        assertThat(exportJob.getStatus()).isEqualTo("PUBLISHED");
        assertThat(budgetThreshold.getStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    void deduplicatesMergedRowsByEventId() {
        UUID sharedEventId = UUID.randomUUID();
        OutboxEventEntity first = eventWithId(sharedEventId, "receipt.review.ready.v1", "{\"v\":1}");
        OutboxEventEntity duplicate =
                eventWithId(sharedEventId, "receipt.review.ready.v1", "{\"v\":1}");

        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of(first, duplicate));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNot("receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of());

        publisher.publishPendingEvents();

        verify(rabbit, times(1))
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("receipt.review.ready.v1"),
                        eq(first.getPayloadJson()),
                        any(CorrelationData.class));
        verify(events, times(1)).save(any(OutboxEventEntity.class));
        assertThat(first.getStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    void marksSuccessfulAndFailedPublishesIndependently() {
        OutboxEventEntity okEvent1 = event("ledger.budget-impact.changed.v1", "{\"txId\":\"1\"}");
        OutboxEventEntity failEvent = event("receipt.review.ready.v1", "{\"receiptId\":\"2\"}");
        OutboxEventEntity okEvent2 = event("budget.threshold.reached.v1", "{\"threshold\":100}");

        when(events.findPublishableByRoutingKeyPrefix(eq("ledger.budget-impact."), anyInt(), anyInt()))
                .thenReturn(List.of(okEvent1));
        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of(failEvent));
        when(events.findPublishableByRoutingKeyPrefix(eq("budget.threshold."), anyInt(), anyInt()))
                .thenReturn(List.of(okEvent2));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNotAny("ledger.budget-impact.", "receipt.review.", "budget.threshold."),
                        anyInt(),
                        anyInt()))
                .thenReturn(List.of());

        doThrow(new AmqpException("Connection failure"))
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("receipt.review.ready.v1"),
                        eq(failEvent.getPayloadJson()),
                        any(CorrelationData.class));

        publisher.publishPendingEvents();

        assertThat(okEvent1.getStatus()).isEqualTo("PUBLISHED");
        assertThat(okEvent1.getPublishedAt()).isNotNull();

        assertThat(failEvent.getStatus()).isEqualTo("FAILED");
        assertThat(failEvent.getRetryCount()).isEqualTo(1);
        assertThat(failEvent.getPublishedAt()).isNull();

        assertThat(okEvent2.getStatus()).isEqualTo("PUBLISHED");
        assertThat(okEvent2.getPublishedAt()).isNotNull();

        verify(events, times(3)).save(any(OutboxEventEntity.class));
    }

    @Test
    void propertiesExposePublishConfirmTimeoutWithDefault5000ms() {
        assertThat(properties.getPublishConfirmTimeoutMs()).isEqualTo(5000L);
        properties.setPublishConfirmTimeoutMs(8000L);
        assertThat(properties.getPublishConfirmTimeoutMs()).isEqualTo(8000L);
    }

    @Test
    void publishesWithCorrelationDataAndMarksPublishedOnPositiveAck() {
        OutboxEventEntity event = event("ledger.budget-impact.changed.v1", "{\"txId\":\"1\"}");
        when(events.findPublishableByRoutingKeyPrefix(eq("ledger.budget-impact."), anyInt(), anyInt()))
                .thenReturn(List.of(event));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNot("ledger.budget-impact."), anyInt(), anyInt()))
                .thenReturn(List.of());

        doAnswer(
                        invocation -> {
                            CorrelationData cd = invocation.getArgument(3);
                            if (cd != null) {
                                cd.getFuture().complete(new CorrelationData.Confirm(true, null));
                            }
                            return null;
                        })
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("ledger.budget-impact.changed.v1"),
                        eq(event.getPayloadJson()),
                        any(CorrelationData.class));

        publisher.publishPendingEvents();

        verify(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("ledger.budget-impact.changed.v1"),
                        eq(event.getPayloadJson()),
                        argThat(
                                (CorrelationData cd) ->
                                        cd != null && event.getEventId().toString().equals(cd.getId())));
        assertThat(event.getStatus()).isEqualTo("PUBLISHED");
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getRetryCount()).isEqualTo(0);
        verify(events).save(event);
    }

    @Test
    void marksFailedWithoutPublishedAtOnNack() {
        OutboxEventEntity event = event("receipt.review.ready.v1", "{\"receiptId\":\"2\"}");
        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of(event));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNot("receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of());

        doAnswer(
                        invocation -> {
                            CorrelationData cd = invocation.getArgument(3);
                            if (cd != null) {
                                cd.getFuture()
                                        .complete(new CorrelationData.Confirm(false, "Broker rejected message"));
                            }
                            return null;
                        })
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("receipt.review.ready.v1"),
                        eq(event.getPayloadJson()),
                        any(CorrelationData.class));

        publisher.publishPendingEvents();

        assertThat(event.getStatus()).isEqualTo("FAILED");
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getRetryCount()).isEqualTo(1);
        verify(events).save(event);
    }

    @Test
    void marksFailedWithoutPublishedAtOnConfirmTimeout() {
        properties.setPublishConfirmTimeoutMs(20L);
        OutboxEventEntity event = event("mail.candidate.ready.v1", "{\"candidateId\":\"3\"}");
        when(events.findPublishableByRoutingKeyPrefix(eq("mail.candidate."), anyInt(), anyInt()))
                .thenReturn(List.of(event));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNot("mail.candidate."), anyInt(), anyInt()))
                .thenReturn(List.of());

        doAnswer(invocation -> null)
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("mail.candidate.ready.v1"),
                        eq(event.getPayloadJson()),
                        any(CorrelationData.class));

        publisher.publishPendingEvents();

        assertThat(event.getStatus()).isEqualTo("FAILED");
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getRetryCount()).isEqualTo(1);
        verify(events).save(event);
    }

    @Test
    void marksFailedWithoutPublishedAtOnSendFailure() {
        OutboxEventEntity event = event("export.job.completed.v1", "{\"jobId\":\"4\"}");
        when(events.findPublishableByRoutingKeyPrefix(eq("export.job."), anyInt(), anyInt()))
                .thenReturn(List.of(event));
        when(events.findPublishableByRoutingKeyPrefix(argThatNot("export.job."), anyInt(), anyInt()))
                .thenReturn(List.of());

        doThrow(new AmqpException("Network unreachable"))
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("export.job.completed.v1"),
                        eq(event.getPayloadJson()),
                        any(CorrelationData.class));

        publisher.publishPendingEvents();

        assertThat(event.getStatus()).isEqualTo("FAILED");
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getRetryCount()).isEqualTo(1);
        verify(events).save(event);
    }

    @Test
    void marksFailedWithoutPublishedAtOnExecutionFailure() {
        OutboxEventEntity event = event("budget.threshold.reached.v1", "{\"threshold\":80}");
        when(events.findPublishableByRoutingKeyPrefix(eq("budget.threshold."), anyInt(), anyInt()))
                .thenReturn(List.of(event));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNot("budget.threshold."), anyInt(), anyInt()))
                .thenReturn(List.of());

        doAnswer(
                        invocation -> {
                            CorrelationData cd = invocation.getArgument(3);
                            if (cd != null) {
                                cd.getFuture()
                                        .completeExceptionally(new RuntimeException("Channel unexpectedly closed"));
                            }
                            return null;
                        })
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("budget.threshold.reached.v1"),
                        eq(event.getPayloadJson()),
                        any(CorrelationData.class));

        publisher.publishPendingEvents();

        assertThat(event.getStatus()).isEqualTo("FAILED");
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getRetryCount()).isEqualTo(1);
        verify(events).save(event);
    }

    @Test
    void
            onInterruptedExceptionRestoresInterruptFlagMarksFailedAndStopsProcessingRemainingCandidates() {
        OutboxEventEntity firstEvent = event("ledger.budget-impact.changed.v1", "{\"txId\":\"1\"}");
        OutboxEventEntity secondEvent = event("receipt.review.ready.v1", "{\"receiptId\":\"2\"}");

        when(events.findPublishableByRoutingKeyPrefix(eq("ledger.budget-impact."), anyInt(), anyInt()))
                .thenReturn(List.of(firstEvent));
        when(events.findPublishableByRoutingKeyPrefix(eq("receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of(secondEvent));
        when(events.findPublishableByRoutingKeyPrefix(
                        argThatNotAny("ledger.budget-impact.", "receipt.review."), anyInt(), anyInt()))
                .thenReturn(List.of());

        doAnswer(
                        invocation -> {
                            Thread.currentThread().interrupt();
                            return null;
                        })
                .when(rabbit)
                .convertAndSend(
                        eq("kakeibo.domain-events"),
                        eq("ledger.budget-impact.changed.v1"),
                        eq(firstEvent.getPayloadJson()),
                        any(CorrelationData.class));

        try {
            publisher.publishPendingEvents();

            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(firstEvent.getStatus()).isEqualTo("FAILED");
            assertThat(firstEvent.getRetryCount()).isEqualTo(1);
            assertThat(firstEvent.getPublishedAt()).isNull();
            verify(events).save(firstEvent);

            verify(rabbit, never())
                    .convertAndSend(
                            eq("kakeibo.domain-events"),
                            eq("receipt.review.ready.v1"),
                            anyString(),
                            any(CorrelationData.class));
            verify(events, never()).save(secondEvent);
            assertThat(secondEvent.getStatus()).isEqualTo("PENDING");
        } finally {
            Thread.interrupted();
        }
    }

    private static String argThatNot(String excludedPrefix) {
        return org.mockito.ArgumentMatchers.argThat(prefix -> !excludedPrefix.equals(prefix));
    }

    private static String argThatNotAny(String... excludedPrefixes) {
        List<String> list = List.of(excludedPrefixes);
        return org.mockito.ArgumentMatchers.argThat(prefix -> !list.contains(prefix));
    }

    private static OutboxEventEntity event(String routingKey, String payloadJson) {
        return eventWithId(UUID.randomUUID(), routingKey, payloadJson);
    }

    private static OutboxEventEntity eventWithId(
            UUID eventId, String routingKey, String payloadJson) {
        OutboxEventEntity event = new OutboxEventEntity();
        event.setEventId(eventId);
        event.setEventType("domain-event");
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
