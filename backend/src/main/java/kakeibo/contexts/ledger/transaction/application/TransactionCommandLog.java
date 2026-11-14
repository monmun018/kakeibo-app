package kakeibo.contexts.ledger.transaction.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Owns mutation command-key normalization, replay lookup, and accepted-command recording. */
public interface TransactionCommandLog {

    /** Validates and normalizes an externally supplied command key. */
    String normalizeCommandKey(String raw);

    /** Returns a previously accepted result, or {@code null} when the key is new. */
    TransactionCommandResult existingResult(UUID userId, String commandKey);

    /** Records an accepted mutation while preserving the persisted command classification. */
    TransactionCommandResult record(
            UUID userId,
            String commandType,
            String commandKey,
            UUID transactionId,
            OffsetDateTime acceptedAt);
}
