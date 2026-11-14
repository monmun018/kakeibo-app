package kakeibo.contexts.ledger.transaction.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Outcome returned for accepted or replayed transaction mutation commands. */
public record TransactionCommandResult(
    UUID transactionId, String commandKey, OffsetDateTime acceptedAt) {}
