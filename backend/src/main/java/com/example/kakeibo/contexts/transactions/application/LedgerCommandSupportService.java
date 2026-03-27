package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.domain.LedgerDomainEvent;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface LedgerCommandSupportService {

    String normalizeCommandKey(String raw);

    LedgerCommandResult existingResult(UUID userId, String commandKey);

    LedgerCommandResult persistCommandAndEvents(
            UUID userId,
            String commandType,
            String commandKey,
            List<UUID> entryIds,
            List<LedgerDomainEvent> events,
            OffsetDateTime acceptedAt);
}
