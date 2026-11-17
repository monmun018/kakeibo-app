package kakeibo.contexts.identity.auth.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for refresh families, active-session verification, and batch cleanup. */
public interface RefreshTokenFamilyJpaRepository
        extends JpaRepository<RefreshTokenFamilyEntity, UUID> {

    /** Acquires the exclusive family lock after its device/token lock has been obtained. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from RefreshTokenFamilyEntity f where f.id = :familyId")
    Optional<RefreshTokenFamilyEntity> findByIdForUpdate(@Param("familyId") UUID familyId);

    /** Returns whether the family and its parent device are unrevoked and within both TTL deadlines. */
    @Query(
            "select (count(f) > 0) from RefreshTokenFamilyEntity f "
                    + "join f.device d "
                    + "where f.id = :familyId "
                    + "and f.user.id = :userId "
                    + "and f.revokedAt is null "
                    + "and d.revokedAt is null "
                    + "and f.idleExpiresAt > :now "
                    + "and f.absoluteExpiresAt > :now")
    boolean isFamilyActive(
            @Param("userId") UUID userId,
            @Param("familyId") UUID familyId,
            @Param("now") OffsetDateTime now);

    /** Returns the subset of {@code familyIds} that remain unrevoked and within both TTL limits. */
    @Query(
            "select f.id from RefreshTokenFamilyEntity f "
                    + "join f.device d "
                    + "where f.id in :familyIds "
                    + "and f.revokedAt is null "
                    + "and d.revokedAt is null "
                    + "and f.idleExpiresAt > :now "
                    + "and f.absoluteExpiresAt > :now")
    List<UUID> findActiveFamilyIds(
            @Param("familyIds") Collection<UUID> familyIds,
            @Param("now") OffsetDateTime now);

    /** Lists all active, unrevoked, non-expired families for a user ordered by recent activity. */
    @Query(
            "select f from RefreshTokenFamilyEntity f join fetch f.device d "
                    + "where f.user.id = :userId "
                    + "and f.revokedAt is null "
                    + "and d.revokedAt is null "
                    + "and f.idleExpiresAt > :now "
                    + "and f.absoluteExpiresAt > :now "
                    + "order by f.lastActiveAt desc")
    List<RefreshTokenFamilyEntity> findActiveByUserId(
            @Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    /** Resolves the stable device ID associated with a family ID owned by {@code userId}. */
    @Query(
            "select f.device.id from RefreshTokenFamilyEntity f "
                    + "where f.id = :familyId and f.user.id = :userId")
    Optional<UUID> findDeviceIdByFamilyIdAndUserId(
            @Param("familyId") UUID familyId, @Param("userId") UUID userId);

    /** Lists the unrevoked families of a device while the caller holds its lock. */
    @Query("select f.id from RefreshTokenFamilyEntity f where f.device.id = :deviceId and f.revokedAt is null")
    List<UUID> findUnrevokedFamilyIdsByDeviceId(@Param("deviceId") UUID deviceId);

    /** Revokes all active families attached to {@code deviceId}. */
    @Modifying
    @Query(
            "update RefreshTokenFamilyEntity f set f.revokedAt = :now, f.revocationReason = :reason "
                    + "where f.device.id = :deviceId and f.revokedAt is null")
    int revokeActiveByDeviceId(
            @Param("deviceId") UUID deviceId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);

    /** Revokes every active family belonging to {@code userId}. */
    @Modifying
    @Query(
            "update RefreshTokenFamilyEntity f set f.revokedAt = :now, f.revocationReason = :reason "
                    + "where f.user.id = :userId and f.revokedAt is null")
    int revokeAllActiveByUserId(
            @Param("userId") UUID userId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);

    /** Revokes all active trusted families across users for policy rollback. */
    @Modifying
    @Query(
            "update RefreshTokenFamilyEntity f set f.revokedAt = :now, f.revocationReason = :reason "
                    + "where f.trusted = true and f.revokedAt is null")
    int revokeAllTrusted(@Param("now") OffsetDateTime now, @Param("reason") String reason);

    /** Deletes a bounded batch of expired or long-revoked families (cascading their tokens). */
    @Modifying
    @Query(
            value =
                    "DELETE FROM refresh_token_families WHERE id IN ("
                            + "SELECT f.id FROM refresh_token_families f "
                            + "WHERE (f.absolute_expires_at < :cutoff "
                            + "   OR (f.revoked_at IS NOT NULL AND f.revoked_at < :cutoff)) "
                            + "AND NOT EXISTS ("
                            + "   SELECT 1 FROM refresh_token_families child WHERE child.successor_family_id = f.id"
                            + ") "
                            + "LIMIT :batchSize"
                            + ")",
            nativeQuery = true)
    int deleteExpiredBatch(
            @Param("cutoff") OffsetDateTime cutoff, @Param("batchSize") int batchSize);
}
