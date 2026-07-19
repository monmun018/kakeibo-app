package com.example.kakeibo.contexts.identity.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshRotationRequestRepository extends JpaRepository<RefreshRotationRequestEntity, UUID> {

    Optional<RefreshRotationRequestEntity> findByConsumedTokenId(UUID consumedTokenId);

    @Modifying
    @Query("delete from RefreshRotationRequestEntity replay where replay.expiresAt <= :now")
    int deleteExpired(@Param("now") OffsetDateTime now);
}
