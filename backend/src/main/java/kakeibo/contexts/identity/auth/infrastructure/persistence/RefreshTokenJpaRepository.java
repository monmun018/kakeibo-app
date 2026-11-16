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

/** Spring Data access for refresh tokens and family/device/user-scoped revocation updates. */
public interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    /** Finds a token by its domain-separated lookup hash. */
    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    /** Looks up the owning device ID for strict lock ordering before acquiring pessimistic locks. */
    @Query("select t.family.device.id from RefreshTokenEntity t where t.tokenHash = :tokenHash")
    Optional<UUID> findDeviceIdByTokenHash(@Param("tokenHash") String tokenHash);

    /** Acquires the exclusive token lock used during refresh rotation. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select t from RefreshTokenEntity t join fetch t.family f join fetch f.device where t.tokenHash = :tokenHash")
    Optional<RefreshTokenEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    /** Checks whether a family still has an active, unconsumed, non-revoked generation-zero token. */
    @Query(
            "select (count(t) > 0) from RefreshTokenEntity t "
                    + "where t.family.id = :familyId "
                    + "and t.generation = 0 "
                    + "and t.revokedAt is null "
                    + "and t.expiresAt > :now")
    boolean hasNonRevokedGenerationZero(
            @Param("familyId") UUID familyId, @Param("now") OffsetDateTime now);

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

    /** Revokes every active token across all families of a device. */
    @Modifying
    @Query(
            "update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = :reason "
                    + "where t.family.device.id = :deviceId and t.consumedAt is null and t.revokedAt is null")
    int revokeActiveByDeviceId(
            @Param("deviceId") UUID deviceId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);

    /** Revokes every active token belonging to {@code userId}. */
    @Modifying
    @Query(
            "update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = :reason "
                    + "where t.user.id = :userId and t.consumedAt is null and t.revokedAt is null")
    int revokeAllActiveByUserId(
            @Param("userId") UUID userId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);

    /** Revokes every active token belonging to trusted families for policy rollback. */
    @Modifying
    @Query(
            "update RefreshTokenEntity t set t.revokedAt = :now, t.revocationReason = :reason "
                    + "where t.family.trusted = true and t.consumedAt is null and t.revokedAt is null")
    int revokeAllTrusted(@Param("now") OffsetDateTime now, @Param("reason") String reason);
}
