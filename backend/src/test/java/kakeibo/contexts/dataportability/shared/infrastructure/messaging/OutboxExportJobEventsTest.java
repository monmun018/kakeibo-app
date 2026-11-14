package kakeibo.contexts.dataportability.shared.infrastructure.messaging;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.application.ExportJobCompletedV1;
import kakeibo.contexts.dataportability.shared.application.ExportJobFailedV1;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

class OutboxExportJobEventsTest {

    @Test
    void appendsCompletedEventToOutboxWithExactRouteAndPayload() {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.save(any(OutboxEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        ObjectMapper objectMapper = new ObjectMapper();
        OutboxExportJobEvents adapter = new OutboxExportJobEvents(repository, objectMapper);

        UUID eventId = UUID.fromString("00000000-0000-7000-8000-000000000051");
        UUID userId = UUID.fromString("00000000-0000-7000-8000-000000000052");
        UUID jobId = UUID.fromString("00000000-0000-7000-8000-000000000053");
        OffsetDateTime now = OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);

        ExportJobCompletedV1 event =
                new ExportJobCompletedV1(eventId, userId, jobId, ExportType.BACKUP, now);
        adapter.append(event);

        verify(repository)
                .save(
                        ArgumentMatchers.argThat(
                                entity -> {
                                    assertThat(entity.getEventId()).isEqualTo(eventId);
                                    assertThat(entity.getEventType()).isEqualTo("ExportJobCompleted");
                                    assertThat(entity.getEventVersion()).isEqualTo(1);
                                    assertThat(entity.getRoutingKey()).isEqualTo("export.job.completed.v1");
                                    assertThat(entity.getAggregateId()).isEqualTo(jobId);
                                    assertThat(entity.getUserId()).isEqualTo(userId);
                                    assertThat(entity.getStatus()).isEqualTo("PENDING");
                                    assertThat(entity.getRetryCount()).isEqualTo(0);
                                    assertThat(entity.getCreatedAt()).isEqualTo(now);
                                    assertThat(entity.getUpdatedAt()).isEqualTo(now);
                                    assertThat(entity.getPayloadJson()).contains(jobId.toString());
                                    assertThat(entity.getPayloadJson()).contains("BACKUP");
                                    return true;
                                }));
    }

    @Test
    void appendsFailedEventToOutboxWithExactRouteAndPayload() {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.save(any(OutboxEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        ObjectMapper objectMapper = new ObjectMapper();
        OutboxExportJobEvents adapter = new OutboxExportJobEvents(repository, objectMapper);

        UUID eventId = UUID.fromString("00000000-0000-7000-8000-000000000061");
        UUID userId = UUID.fromString("00000000-0000-7000-8000-000000000062");
        UUID jobId = UUID.fromString("00000000-0000-7000-8000-000000000063");
        OffsetDateTime now = OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);

        ExportJobFailedV1 event =
                new ExportJobFailedV1(eventId, userId, jobId, ExportType.TRANSACTIONS, now);
        adapter.append(event);

        verify(repository)
                .save(
                        ArgumentMatchers.argThat(
                                entity -> {
                                    assertThat(entity.getEventId()).isEqualTo(eventId);
                                    assertThat(entity.getEventType()).isEqualTo("ExportJobFailed");
                                    assertThat(entity.getEventVersion()).isEqualTo(1);
                                    assertThat(entity.getRoutingKey()).isEqualTo("export.job.failed.v1");
                                    assertThat(entity.getAggregateId()).isEqualTo(jobId);
                                    assertThat(entity.getUserId()).isEqualTo(userId);
                                    assertThat(entity.getStatus()).isEqualTo("PENDING");
                                    assertThat(entity.getRetryCount()).isEqualTo(0);
                                    assertThat(entity.getCreatedAt()).isEqualTo(now);
                                    assertThat(entity.getUpdatedAt()).isEqualTo(now);
                                    assertThat(entity.getPayloadJson()).contains(jobId.toString());
                                    assertThat(entity.getPayloadJson()).contains("TRANSACTIONS");
                                    return true;
                                }));
    }
}
