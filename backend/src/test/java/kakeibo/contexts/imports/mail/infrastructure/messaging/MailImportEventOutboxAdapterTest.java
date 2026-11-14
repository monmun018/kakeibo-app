package kakeibo.contexts.imports.mail.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class MailImportEventOutboxAdapterTest {
    @Test
    void appendsOnlyTheVersionedMailRunEventToTheDurableOutbox() throws Exception {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.save(any(OutboxEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        MailImportEventOutboxAdapter adapter =
                new MailImportEventOutboxAdapter(
                        repository, new ObjectMapper(), new MailImportMessagingProperties());
        UUID runId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        OffsetDateTime occurredAt = OffsetDateTime.of(2026, 8, 9, 12, 0, 0, 0, ZoneOffset.UTC);

        OutboxEventEntity event = adapter.append(new MailImportRunQueuedEvent(runId));

        assertThat(event.getRoutingKey()).isEqualTo("mail-import.run.process");
        assertThat(event.getAggregateId()).isEqualTo(runId);
        assertThat(event.getPayloadJson()).contains(runId.toString());
        assertThat(event.getEventType()).isEqualTo("MailImportRunQueued");
        adapter.appendInitialRunQueued(runId, userId, occurredAt);
    }
}
