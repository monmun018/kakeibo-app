package com.example.kakeibo.contexts.transactions.application;

import java.time.OffsetDateTime;
import java.util.UUID;

public interface TransactionCommandPort {

    String normalizeCommandKey(String raw);

    TransactionCommandResult existingResult(UUID userId, String commandKey);

    TransactionCommandResult persist(
            UUID userId,
            String commandType,
            String commandKey,
            UUID transactionId,
            OffsetDateTime acceptedAt);
}
