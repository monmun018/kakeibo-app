package kakeibo.contexts.ledger.account.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repository interface for persisting and querying account source document cleanup tasks. */
public interface AccountSourceCleanupRepository {

    /**
     * Persists a cleanup record.
     *
     * @param cleanup the cleanup task to save
     * @return the saved cleanup task
     */
    AccountSourceCleanup save(AccountSourceCleanup cleanup);

    /**
     * Finds a cleanup record by its unique identifier.
     *
     * @param id cleanup identifier
     * @return optional cleanup task if found
     */
    Optional<AccountSourceCleanup> findById(UUID id);

    /**
     * Queries pending cleanup tasks up to the given limit, ordered by creation time.
     *
     * @param limit maximum number of records to return
     * @return list of pending cleanup tasks
     */
    List<AccountSourceCleanup> findPendingCleanups(int limit);
}
