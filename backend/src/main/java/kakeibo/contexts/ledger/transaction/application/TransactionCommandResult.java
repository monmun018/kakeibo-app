package kakeibo.contexts.ledger.transaction.application;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionCommandResult(
    UUID transactionId, String commandKey, OffsetDateTime acceptedAt) {}
