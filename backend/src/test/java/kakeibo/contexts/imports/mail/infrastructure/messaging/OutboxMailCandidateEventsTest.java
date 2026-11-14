package kakeibo.contexts.imports.mail.infrastructure.messaging;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

class OutboxMailCandidateEventsTest {

    @Test
    void appendsMailCandidateReadyEventToOutboxWithExactRouteAndPayload() throws Exception {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.save(any(OutboxEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        ObjectMapper objectMapper = new ObjectMapper();
        OutboxMailCandidateEvents adapter = new OutboxMailCandidateEvents(repository, objectMapper);

        UUID eventId = UUID.fromString("00000000-0000-7000-8000-000000000041");
        UUID userId = UUID.fromString("00000000-0000-7000-8000-000000000042");
        UUID candidateId = UUID.fromString("00000000-0000-7000-8000-000000000043");
        OffsetDateTime now = OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);

        MailImportCandidateReadyV1 event =
                new MailImportCandidateReadyV1(eventId, userId, candidateId, now);
        adapter.append(event);

        verify(repository)
                .save(
                        ArgumentMatchers.argThat(
                                entity -> {
                                    assertThat(entity.getEventId()).isEqualTo(eventId);
                                    assertThat(entity.getEventType()).isEqualTo("MailImportCandidateReady");
                                    assertThat(entity.getEventVersion()).isEqualTo(1);
                                    assertThat(entity.getRoutingKey()).isEqualTo("mail.candidate.ready.v1");
                                    assertThat(entity.getAggregateId()).isEqualTo(candidateId);
                                    assertThat(entity.getUserId()).isEqualTo(userId);
                                    assertThat(entity.getStatus()).isEqualTo("PENDING");
                                    assertThat(entity.getRetryCount()).isEqualTo(0);
                                    assertThat(entity.getCreatedAt()).isEqualTo(now);
                                    assertThat(entity.getUpdatedAt()).isEqualTo(now);
                                    assertThat(entity.getPayloadJson()).contains(candidateId.toString());
                                    return true;
                                }));
    }
}
