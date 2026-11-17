package kakeibo.contexts.dataportability.csv.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Domain port for persisting and querying CSV import sessions. */
public interface CsvImportSessionRepository {

    /** Saves a CSV import session aggregate. */
    CsvImportSession save(CsvImportSession session);

    /** Finds a session by its unique identifier and owning user. */
    Optional<CsvImportSession> findByIdAndUserId(UUID id, UUID userId);

    /** Finds and pessimistically locks a session row for consistent configuration/commit transitions. */
    Optional<CsvImportSession> findByIdAndUserIdForUpdate(UUID id, UUID userId);

    /** Acquires a transaction-scoped advisory lock serializing CSV commits for a user. */
    void acquireUserCommitLock(UUID userId, String namespace);

    /** Lists recent import sessions belonging to a specific user. */
    List<CsvImportSession> findByUserId(UUID userId, int limit);

    /** Finds sessions that have passed their expiration timestamp. */
    List<CsvImportSession> findExpiredSessions(OffsetDateTime now, int limit);
}
