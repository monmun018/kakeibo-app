package kakeibo.contexts.imports.mail.infrastructure.messaging;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class MailImportOutboxPublisherJobTest {
    @Test
    void durablePendingEventPublishesAfterCrashAndIsSkippedOnTheNextPublisherInvocation() {
        OutboxEventRepository events = mock(OutboxEventRepository.class);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        OutboxEventEntity event = event("mail-import.run.process");
        when(events.findPublishableByRoutingKeyPrefix(eq("mail-import."), anyInt(), eq(100)))
                .thenReturn(List.of(event), List.of());
        when(events.findPublishableByRoutingKeyPrefix(
                        eq("ledger.transaction.deleted."), anyInt(), eq(100)))
                .thenReturn(List.of());

        MailImportOutboxPublisherJob publisher =
                new MailImportOutboxPublisherJob(events, rabbit, new MailImportMessagingProperties());
        publisher.publishPendingEvents();
        publisher.publishPendingEvents();

        verify(rabbit)
                .convertAndSend("kakeibo.mail-import", event.getRoutingKey(), event.getPayloadJson());
        verify(events).save(event);
        assertThat(event.getStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    void publishesEachMailOrDeletionEventOnceAndLeavesReceiptEventsUntouched() {
        OutboxEventRepository events = mock(OutboxEventRepository.class);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        OutboxEventEntity run = event("mail-import.run.process");
        OutboxEventEntity deletion = event("ledger.transaction.deleted.v1");
        OutboxEventEntity receipt = event("receipt.ocr.requested");
        when(events.findPublishableByRoutingKeyPrefix(eq("mail-import."), anyInt(), eq(100)))
                .thenReturn(List.of(run));
        when(events.findPublishableByRoutingKeyPrefix(
                        eq("ledger.transaction.deleted."), anyInt(), eq(100)))
                .thenReturn(List.of(run, deletion));

        MailImportMessagingProperties properties = new MailImportMessagingProperties();
        new MailImportOutboxPublisherJob(events, rabbit, properties).publishPendingEvents();

        verify(rabbit).convertAndSend("kakeibo.mail-import", run.getRoutingKey(), run.getPayloadJson());
        verify(rabbit)
                .convertAndSend("kakeibo.mail-import", deletion.getRoutingKey(), deletion.getPayloadJson());
        verify(events, Mockito.times(2))
                .save(ArgumentMatchers.any(OutboxEventEntity.class));
        assertThat(run.getStatus()).isEqualTo("PUBLISHED");
        assertThat(deletion.getStatus()).isEqualTo("PUBLISHED");
        assertThat(receipt.getStatus()).isEqualTo("PENDING");
    }

    private static OutboxEventEntity event(String routingKey) {
        OutboxEventEntity event = new OutboxEventEntity();
        event.setEventId(UUID.randomUUID());
        event.setEventType("test");
        event.setEventVersion(1);
        event.setRoutingKey(routingKey);
        event.setAggregateId(UUID.randomUUID());
        event.setUserId(UUID.randomUUID());
        event.setPayloadJson("{}");
        event.setStatus("PENDING");
        event.setRetryCount(0);
        event.setCreatedAt(OffsetDateTime.now());
        event.setUpdatedAt(OffsetDateTime.now());
        return event;
    }
}
