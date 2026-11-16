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

/** Spring Data access for browser session devices and user-scoped revocation updates. */
public interface AuthDeviceJpaRepository extends JpaRepository<AuthDeviceEntity, UUID> {

    /** Acquires the exclusive lock on a device before locking its family or tokens. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from AuthDeviceEntity d where d.id = :deviceId")
    Optional<AuthDeviceEntity> findByIdForUpdate(@Param("deviceId") UUID deviceId);

    /** Acquires the exclusive lock on a user-owned device for revocation. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from AuthDeviceEntity d where d.id = :deviceId and d.user.id = :userId")
    Optional<AuthDeviceEntity> findByIdAndUserIdForUpdate(
            @Param("deviceId") UUID deviceId, @Param("userId") UUID userId);

    /** Revokes every active device belonging to the user. */
    @Modifying
    @Query(
            "update AuthDeviceEntity d set d.revokedAt = :now, d.revocationReason = :reason "
                    + "where d.user.id = :userId and d.revokedAt is null")
    int revokeAllByUserId(
            @Param("userId") UUID userId,
            @Param("now") OffsetDateTime now,
            @Param("reason") String reason);

    /** Revokes all active trusted devices across users for policy rollback. */
    @Modifying
    @Query(
            "update AuthDeviceEntity d set d.revokedAt = :now, d.revocationReason = :reason "
                    + "where d.trusted = true and d.revokedAt is null")
    int revokeAllTrusted(@Param("now") OffsetDateTime now, @Param("reason") String reason);

    /** Deletes a bounded batch of devices whose families have all been pruned. */
    @Modifying
    @Query(
            value =
                    "DELETE FROM auth_devices WHERE id IN ("
                            + "SELECT d.id FROM auth_devices d "
                            + "WHERE d.revoked_at IS NOT NULL AND d.revoked_at < :cutoff "
                            + "AND NOT EXISTS (SELECT 1 FROM refresh_token_families f WHERE f.device_id = d.id) "
                            + "LIMIT :batchSize"
                            + ")",
            nativeQuery = true)
    int deleteOrphanedRevokedBatch(
            @Param("cutoff") OffsetDateTime cutoff, @Param("batchSize") int batchSize);
}
