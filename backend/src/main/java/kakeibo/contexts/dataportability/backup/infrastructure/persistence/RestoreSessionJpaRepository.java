package kakeibo.contexts.dataportability.backup.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for restore sessions. */
public interface RestoreSessionJpaRepository extends JpaRepository<RestoreSessionEntity, UUID> {

    Optional<RestoreSessionEntity> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Fetches the oldest {@code CLEANUP_PENDING} restore sessions up to {@code limit} rows for
     * asynchronous source-document cleanup retries.
     */
    @Query(
            value =
                    "SELECT * FROM restore_sessions WHERE status = 'CLEANUP_PENDING' ORDER BY created_at ASC"
                            + " LIMIT :limit",
            nativeQuery = true)
    List<RestoreSessionEntity> findCleanupPendingSessions(@Param("limit") int limit);

    /** Returns {@code true} if the user currently has any restore session awaiting cleanup. */
    @Query(
            value =
                    "SELECT EXISTS(SELECT 1 FROM restore_sessions WHERE user_id = :userId"
                            + " AND status = 'CLEANUP_PENDING')",
            nativeQuery = true)
    boolean existsCleanupPendingByUserId(@Param("userId") UUID userId);

    /** Fetches the user's most recent restore sessions ordered newest-first, capped at {@code limit}. */
    @Query(
            value =
                    "SELECT * FROM restore_sessions WHERE user_id = :userId ORDER BY created_at DESC"
                            + " LIMIT :limit",
            nativeQuery = true)
    List<RestoreSessionEntity> findByUserIdWithLimit(
            @Param("userId") UUID userId, @Param("limit") int limit);

    /**
     * Fetches expired restore sessions (excluding {@code CLEANUP_PENDING} and already-purged
     * {@code EXPIRED} rows) ordered oldest-expiry-first, capped at {@code limit}.
     */
    @Query(
            value =
                    "SELECT * FROM restore_sessions WHERE status != 'CLEANUP_PENDING' AND"
                            + " (status != 'EXPIRED' OR file_path IS NOT NULL) AND expires_at <= :now"
                            + " ORDER BY expires_at ASC LIMIT :limit",
            nativeQuery = true)
    List<RestoreSessionEntity> findExpiredSessions(
            @Param("now") OffsetDateTime now, @Param("limit") int limit);
}
