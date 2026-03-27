package com.example.kakeibo.contexts.transactions.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record LedgerCommandResult(
        List<UUID> entryIds,
        String commandKey,
        List<UUID> ledgerEventIds,
        OffsetDateTime acceptedAt) {
}
