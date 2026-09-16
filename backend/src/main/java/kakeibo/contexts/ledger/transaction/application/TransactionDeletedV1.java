package kakeibo.contexts.ledger.transaction.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Versioned Ledger application event emitted when a transaction is soft-deleted. */
public record TransactionDeletedV1(
    UUID eventId, UUID transactionId, UUID userId, OffsetDateTime deletedAt) {}
