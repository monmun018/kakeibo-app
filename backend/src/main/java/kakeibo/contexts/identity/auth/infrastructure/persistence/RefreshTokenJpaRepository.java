package kakeibo.contexts.identity.auth.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for refresh tokens and family-scoped revocation updates. */
public interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    /** Finds a token by its domain-separated lookup hash. */
    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    /** Acquires the exclusive token lock used as the first lock in refresh rotation ordering. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshTokenEntity t join fetch t.family where t.tokenHash = :tokenHash")
    Optional<RefreshTokenEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    /** Revokes a user's tokens and any expired tokens for the legacy bulk-revocation workflow. */
    @Modifying
    @Query(
            "update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = 'legacy_bulk_revoke' "
                    + "where t.user.id = :userId or t.expiresAt < :now")
    int revokeByUserOrExpired(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    /** Revokes every unconsumed, non-revoked token in the specified family. */
    @Modifying
    @Query(
            "update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = :reason "
                    + "where t.family.id = :familyId and t.consumedAt is null and t.revokedAt is null")
    int revokeActiveByFamily(
            @Param("familyId") UUID familyId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);
}
