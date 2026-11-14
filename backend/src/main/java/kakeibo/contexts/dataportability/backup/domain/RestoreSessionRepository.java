package kakeibo.contexts.dataportability.backup.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Domain port for persisting and querying restore sessions. */
public interface RestoreSessionRepository {

    /** Saves a restore session aggregate. */
    RestoreSession save(RestoreSession session);

    /** Finds a restore session by its ID and user. */
    Optional<RestoreSession> findByIdAndUserId(UUID id, UUID userId);

    /** Finds a restore session by its ID. */
    Optional<RestoreSession> findById(UUID id);

    /** Lists past restore sessions for a user. */
    List<RestoreSession> findByUserId(UUID userId, int limit);

    /** Finds sessions that have expired past the given timestamp. */
    List<RestoreSession> findExpiredSessions(OffsetDateTime now, int limit);

    /** Finds clean restores awaiting durable source-registry cleanup. */
    List<RestoreSession> findCleanupPendingSessions(int limit);

    /** Returns whether this user already has an unfinished clean-restore cleanup. */
    boolean existsCleanupPendingByUserId(UUID userId);

    /** Serializes concurrent restore commits for the same user inside the active transaction. */
    default void lockUserForRestore(UUID userId) {}
}
