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

  @Query(
      value =
          "SELECT * FROM restore_sessions WHERE user_id = :userId ORDER BY created_at DESC"
              + " LIMIT :limit",
      nativeQuery = true)
  List<RestoreSessionEntity> findByUserIdWithLimit(
      @Param("userId") UUID userId, @Param("limit") int limit);

  @Query(
      value =
          "SELECT * FROM restore_sessions WHERE (status != 'EXPIRED' OR file_path IS NOT NULL) AND"
              + " expires_at <= :now ORDER BY expires_at ASC LIMIT :limit",
      nativeQuery = true)
  List<RestoreSessionEntity> findExpiredSessions(
      @Param("now") OffsetDateTime now, @Param("limit") int limit);
}
