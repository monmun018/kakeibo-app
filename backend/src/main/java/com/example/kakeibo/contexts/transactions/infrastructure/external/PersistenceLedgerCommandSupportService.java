package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.contexts.transactions.application.LedgerCommandResult;
import com.example.kakeibo.contexts.transactions.application.LedgerCommandSupportService;
import com.example.kakeibo.contexts.transactions.domain.LedgerDomainEvent;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerCommandEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerCommandRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
public class PersistenceLedgerCommandSupportService implements LedgerCommandSupportService {

    private static final int COMMAND_KEY_MAX = 120;

    private final LedgerCommandRepository ledgerCommandRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public PersistenceLedgerCommandSupportService(
            LedgerCommandRepository ledgerCommandRepository,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper) {
        this.ledgerCommandRepository = ledgerCommandRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public String normalizeCommandKey(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("commandKey is required");
        }
        String normalized = raw.trim();
        if (normalized.length() > COMMAND_KEY_MAX) {
            throw new IllegalArgumentException("commandKey max length is 120");
        }
        return normalized;
    }

    @Override
    public LedgerCommandResult existingResult(UUID userId, String commandKey) {
        return ledgerCommandRepository.findByUserIdAndCommandKey(userId, commandKey)
                .map(this::toResult)
                .orElse(null);
    }

    @Override
    public LedgerCommandResult persistCommandAndEvents(
            UUID userId,
            String commandType,
            String commandKey,
            List<UUID> entryIds,
            List<LedgerDomainEvent> events,
            OffsetDateTime acceptedAt) {
        LedgerCommandEntity command = new LedgerCommandEntity();
        command.setUserId(userId);
        command.setCommandType(commandType.toUpperCase(Locale.ROOT));
        command.setCommandKey(commandKey);
        command.setResultEntryIds(toCsv(entryIds));
        command.setCreatedAt(acceptedAt);
        try {
            ledgerCommandRepository.save(command);
        } catch (DataIntegrityViolationException ex) {
            LedgerCommandResult existing = existingResult(userId, commandKey);
            if (existing != null) {
                return existing;
            }
            throw ex;
        }

        for (LedgerDomainEvent event : events) {
            OutboxEventEntity outbox = new OutboxEventEntity();
            outbox.setEventId(event.eventId());
            outbox.setEventType(event.eventType());
            outbox.setEventVersion(1);
            outbox.setRoutingKey(event.routingKey());
            outbox.setAggregateId(event.aggregateId());
            outbox.setUserId(event.userId());
            outbox.setPayloadJson(toJson(event));
            outbox.setStatus("PENDING");
            outbox.setRetryCount(0);
            outbox.setCreatedAt(acceptedAt);
            outbox.setUpdatedAt(acceptedAt);
            outboxEventRepository.save(outbox);
        }

        return new LedgerCommandResult(
                entryIds,
                commandKey,
                events.stream().map(LedgerDomainEvent::eventId).toList(),
                acceptedAt);
    }

    private LedgerCommandResult toResult(LedgerCommandEntity command) {
        return new LedgerCommandResult(
                parseCsv(command.getResultEntryIds()),
                command.getCommandKey(),
                List.of(),
                command.getCreatedAt());
    }

    private String toCsv(List<UUID> ids) {
        return ids.stream().map(UUID::toString).reduce((a, b) -> a + "," + b).orElse("");
    }

    private List<UUID> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .filter(token -> !token.isBlank())
                .map(UUID::fromString)
                .toList();
    }

    private String toJson(LedgerDomainEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Cannot serialize ledger event");
        }
    }
}
