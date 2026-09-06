package kakeibo.contexts.ledger.account.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Synchronous preparation boundary before account deletion removes transaction foreign keys. */
public record AccountTransactionsPurging(
    UUID userId,
    UUID accountId,
    boolean deleteActiveTransactions,
    boolean deleteActiveTransfers,
    OffsetDateTime occurredAt) {}
