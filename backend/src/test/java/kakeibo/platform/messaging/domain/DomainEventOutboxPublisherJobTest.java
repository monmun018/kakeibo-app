package kakeibo.platform.messaging.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
            "kakeibo.domain-events",
            "ledger.budget-impact.changed.v1",
            budgetImpact.getPayloadJson());
    verify(rabbit)
        .convertAndSend(
            "kakeibo.domain-events", "receipt.review.ready.v1", receiptReview.getPayloadJson());
    verify(rabbit)
        .convertAndSend(
            "kakeibo.domain-events", "mail.candidate.ready.v1", mailCandidate.getPayloadJson());
    verify(rabbit)
        .convertAndSend(
            "kakeibo.domain-events", "export.job.completed.v1", exportJob.getPayloadJson());
    verify(rabbit)
        .convertAndSend(
            "kakeibo.domain-events",
            "budget.threshold.reached.v1",
            budgetThreshold.getPayloadJson());
    verify(rabbit, never())
        .convertAndSend(eq("kakeibo.domain-events"), eq("receipt.ocr.job.queued.v1"), anyString());
    verify(rabbit, never())
        .convertAndSend(eq("kakeibo.domain-events"), eq("mail-import.run.process"), anyString());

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
        .convertAndSend("kakeibo.domain-events", "receipt.review.ready.v1", first.getPayloadJson());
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
            "kakeibo.domain-events", "receipt.review.ready.v1", failEvent.getPayloadJson());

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
