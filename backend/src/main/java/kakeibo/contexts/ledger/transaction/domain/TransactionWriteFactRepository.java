package kakeibo.contexts.ledger.transaction.domain;

import java.util.UUID;

/** Reads and locks current persistence facts required immediately before a transaction write. */
public interface TransactionWriteFactRepository {

    /**
     * Returns current owned account and optional category facts under database locks, bypassing any
     * managed entity snapshots already present in the surrounding persistence context.
     */
    TransactionWriteFacts lockOwned(UUID userId, UUID accountId, UUID categoryId);
}
