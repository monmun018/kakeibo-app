package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptCommand;

/** Port interface for persisting and loading {@link ReceiptCommand} idempotency records. */
public interface ReceiptCommandRepository {
    /**
     * Looks up a previously recorded command by its {@code (ownerId, idempotencyKey)} pair, or
     * returns {@link Optional#empty()} when no matching idempotency record exists.
     */
    Optional<ReceiptCommand> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);

    /** Persists a command idempotency record and returns the saved state. */
    ReceiptCommand save(ReceiptCommand command);
}
