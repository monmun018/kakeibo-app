package kakeibo.contexts.ledger.transaction.application;

import java.util.UUID;

/** Command requesting idempotent soft-deletion of a user's ledger transaction. */
public record DeleteEntryCommand(UUID userId, String commandKey, UUID transactionId) {}
