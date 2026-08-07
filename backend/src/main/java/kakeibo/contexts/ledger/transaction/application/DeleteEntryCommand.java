package kakeibo.contexts.ledger.transaction.application;

import java.util.UUID;

public record DeleteEntryCommand(UUID userId, String commandKey, UUID transactionId) {}
