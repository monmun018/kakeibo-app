package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for encrypted rotation replay rows. */
public interface RefreshRotationRequestJpaRepository
        extends JpaRepository<RefreshRotationRequestEntity, UUID> {

    /** Finds the exact replay stored for a consumed refresh token. */
    Optional<RefreshRotationRequestEntity> findByConsumedTokenId(UUID consumedTokenId);

    /** Deletes replay rows whose idempotency window has ended at or before the supplied time. */
    @Modifying
    @Query("delete from RefreshRotationRequestEntity replay where replay.expiresAt <= :now")
    int deleteExpired(@Param("now") OffsetDateTime now);
}
