package kakeibo.contexts.ledger.transaction.application;

import java.util.UUID;

/** Identifies a Ledger category that must belong to the acting user. */
public record ValidateTransactionCategoryCommand(UUID userId, UUID categoryId) {}
