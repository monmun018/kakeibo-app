package kakeibo.contexts.imports.mail.infrastructure.messaging;

import kakeibo.contexts.imports.mail.application.port.MailCandidateEvents;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Serializes mail import candidate events to the durable transactional outbox. */
@Component
public class OutboxMailCandidateEvents implements MailCandidateEvents {
    private static final String ROUTING_KEY = "mail.candidate.ready.v1";

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    /**
     * Constructs the outbox adapter for mail candidate events.
     *
     * @param repository outbox persistence repository
     * @param objectMapper JSON serializer for outbox payloads
     */
    public OutboxMailCandidateEvents(OutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void append(MailImportCandidateReadyV1 event) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setEventId(event.eventId());
        entity.setEventType("MailImportCandidateReady");
        entity.setEventVersion(1);
        entity.setRoutingKey(ROUTING_KEY);
        entity.setAggregateId(event.importCandidateId());
        entity.setUserId(event.userId());
        entity.setPayloadJson(writeJson(event));
        entity.setStatus("PENDING");
        entity.setRetryCount(0);
        entity.setCreatedAt(event.occurredAt());
        entity.setUpdatedAt(event.occurredAt());
        repository.save(entity);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Failed to serialize mail candidate outbox event", exception);
        }
    }
}
