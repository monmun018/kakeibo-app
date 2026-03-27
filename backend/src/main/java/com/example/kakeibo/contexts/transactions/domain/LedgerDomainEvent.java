package com.example.kakeibo.contexts.transactions.domain;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record LedgerDomainEvent(
        UUID eventId,
        String eventType,
        String routingKey,
        UUID userId,
        UUID aggregateId,
        OffsetDateTime occurredAt,
        Map<String, Object> payload) {
}
