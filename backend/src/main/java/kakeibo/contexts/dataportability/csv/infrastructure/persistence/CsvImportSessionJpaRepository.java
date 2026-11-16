package kakeibo.contexts.dataportability.csv.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for CSV import sessions. */
public interface CsvImportSessionJpaRepository extends JpaRepository<CsvImportSessionEntity, UUID> {

    Optional<CsvImportSessionEntity> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM CsvImportSessionEntity s WHERE s.id = :id AND s.userId = :userId")
    Optional<CsvImportSessionEntity> findByIdAndUserIdForUpdate(
            @Param("id") UUID id, @Param("userId") UUID userId);

    @Query(
            value =
                    "SELECT * FROM csv_import_sessions WHERE user_id = :userId ORDER BY created_at DESC"
                            + " LIMIT :limit",
            nativeQuery = true)
    List<CsvImportSessionEntity> findByUserIdWithLimit(
            @Param("userId") UUID userId, @Param("limit") int limit);

    @Query(
            value =
                    "SELECT * FROM csv_import_sessions WHERE (status != 'EXPIRED' OR raw_payload_path IS NOT NULL OR error_report_path IS NOT NULL) AND"
                            + " expires_at <= :now ORDER BY expires_at ASC LIMIT :limit",
            nativeQuery = true)
    List<CsvImportSessionEntity> findExpiredSessions(
            @Param("now") OffsetDateTime now, @Param("limit") int limit);
}
