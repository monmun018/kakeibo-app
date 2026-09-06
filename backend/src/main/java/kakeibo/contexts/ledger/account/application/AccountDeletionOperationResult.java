package kakeibo.contexts.ledger.account.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Result containing the executed safe-deletion operation receipt. */
public record AccountDeletionOperationResult(
    UUID operationId,
    UUID accountId,
    String transferPolicy,
    long convertedTransfersCount,
    long deletedTransfersCount,
    long purgedTransactionsCount,
    List<UUID> affectedCounterpartAccountIds,
    OffsetDateTime completedAt) {}
