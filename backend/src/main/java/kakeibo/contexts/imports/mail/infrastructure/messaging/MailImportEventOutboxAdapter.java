package kakeibo.contexts.imports.mail.infrastructure.messaging;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Writes only Mail Import run events to the shared durable outbox. */
@Component
@RequiredArgsConstructor
public class MailImportEventOutboxAdapter implements MailImportOutboxPort {
    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;
    private final MailImportMessagingProperties properties;

    @Override
    public void appendInitialRunQueued(UUID runId, UUID userId, OffsetDateTime occurredAt) {
        append(runId, userId, occurredAt);
    }

    @Override
    public boolean appendContinuationQueued(ClaimedRunSlice slice, OffsetDateTime occurredAt) {
        append(slice.runId(), slice.userId(), occurredAt);
        return true;
    }

    /** Creates the sole versioned payload accepted by the Mail Import run consumer. */
    OutboxEventEntity append(MailImportRunQueuedEvent event) {
        return append(event.runId(), UuidGenerator.nextUuid(), OffsetDateTime.now());
    }

    private OutboxEventEntity append(UUID runId, UUID userId, OffsetDateTime occurredAt) {
        OutboxEventEntity row = new OutboxEventEntity();
        row.setEventId(UuidGenerator.nextUuid());
        row.setEventType("MailImportRunQueued");
        row.setEventVersion(1);
        row.setRoutingKey(properties.getRunRoutingKey());
        row.setAggregateId(runId);
        row.setUserId(userId);
        row.setPayloadJson(json(new MailImportRunQueuedEvent(runId)));
        row.setStatus("PENDING");
        row.setRetryCount(0);
        row.setCreatedAt(occurredAt);
        row.setUpdatedAt(occurredAt);
        return repository.save(row);
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Failed to serialize mail import outbox event", exception);
        }
    }
}
