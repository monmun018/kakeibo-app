package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptCommand;

/** Port interface for persisting and loading {@link ReceiptCommand} idempotency records. */
public interface ReceiptCommandRepository {
    /**
     * Looks up a previously recorded command by its {@code (ownerId, idempotencyKey)} pair, or
     * returns {@link Optional#empty()} when no matching idempotency record exists.
     */
    Optional<ReceiptCommand> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);

    /** Persists a command idempotency record and returns the saved state. */
    ReceiptCommand save(ReceiptCommand command);

    /**
     * Atomically inserts a {@code STARTED} idempotency record, returning {@code false} if a record
     * already exists for the {@code (ownerId, idempotencyKey)} pair.
     */
    boolean tryInsertStarted(
            UUID ownerId, String idempotencyKey, String commandType, String requestHash);

    /**
     * Marks an existing idempotency record as {@code SUCCEEDED} and persists its serialized JSON
     * response snapshot.
     */
    void markSucceeded(UUID ownerId, String idempotencyKey, String storedResponseJson);
}
