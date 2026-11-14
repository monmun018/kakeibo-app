package kakeibo.contexts.dataportability.shared.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for export jobs. */
public interface ExportJobJpaRepository extends JpaRepository<ExportJobEntity, UUID> {

    Optional<ExportJobEntity> findByIdAndUserId(UUID id, UUID userId);

    @Query(
            value =
                    "SELECT * FROM export_jobs WHERE user_id = :userId ORDER BY created_at DESC LIMIT"
                            + " :limit",
            nativeQuery = true)
    List<ExportJobEntity> findByUserIdWithLimit(
            @Param("userId") UUID userId, @Param("limit") int limit);

    @Query(
            value =
                    "SELECT * FROM export_jobs WHERE status = 'QUEUED' ORDER BY created_at ASC LIMIT 1 FOR"
                            + " UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<ExportJobEntity> claimNextQueuedJob();

    @Query(
            value =
                    "SELECT * FROM export_jobs WHERE status IN ('COMPLETED', 'FAILED') AND expires_at <="
                            + " :now ORDER BY expires_at ASC LIMIT :limit",
            nativeQuery = true)
    List<ExportJobEntity> findExpiredJobs(
            @Param("now") OffsetDateTime now, @Param("limit") int limit);
}
