package kakeibo.contexts.ledger.transaction.domain;

import java.util.Optional;
import java.util.UUID;

/** Persists and reloads transaction aggregates without owning workflow side effects. */
public interface TransactionRepository {

    /** Inserts or updates one aggregate according to its identity. */
    Transaction save(Transaction transaction);

    /** Loads an active transaction only when it belongs to the supplied user. */
    Optional<Transaction> findActive(UUID userId, UUID transactionId);

    /** Finds a transaction previously accepted with the supplied source idempotency key. */
    Optional<Transaction> findByIdempotencyKey(UUID userId, String idempotencyKey);
}
