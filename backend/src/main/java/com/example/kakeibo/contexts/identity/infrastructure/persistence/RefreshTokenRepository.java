package com.example.kakeibo.contexts.identity.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshTokenEntity t join fetch t.family where t.tokenHash = :tokenHash")
    Optional<RefreshTokenEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = 'legacy_bulk_revoke' "
            + "where t.user.id = :userId or t.expiresAt < :now")
    int revokeByUserOrExpired(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    @Modifying
    @Query("update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = :reason "
            + "where t.family.id = :familyId and t.consumedAt is null and t.revokedAt is null")
    int revokeActiveByFamily(
            @Param("familyId") UUID familyId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);
}
