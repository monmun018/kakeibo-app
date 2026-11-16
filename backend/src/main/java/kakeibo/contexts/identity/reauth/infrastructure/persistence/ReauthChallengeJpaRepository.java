package kakeibo.contexts.identity.reauth.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for email re-authentication challenges and batch expiry pruning. */
public interface ReauthChallengeJpaRepository extends JpaRepository<ReauthChallengeEntity, UUID> {

    /** Locks the latest open challenge matching user, session family, action, and target digest. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select c from ReauthChallengeEntity c "
                    + "where c.user.id = :userId "
                    + "and c.family.id = :familyId "
                    + "and c.action = :action "
                    + "and c.targetHash = :targetHash "
                    + "and c.verifiedAt is null "
                    + "and c.invalidatedAt is null "
                    + "order by c.createdAt desc limit 1")
    Optional<ReauthChallengeEntity> findLatestOpenForUpdate(
            @Param("userId") UUID userId,
            @Param("familyId") UUID familyId,
            @Param("action") String action,
            @Param("targetHash") String targetHash);

    /** Invalidates prior open challenges for the same user, family, and action before issuing a new one. */
    @Modifying
    @Query(
            "update ReauthChallengeEntity c set c.invalidatedAt = :now "
                    + "where c.user.id = :userId "
                    + "and c.family.id = :familyId "
                    + "and c.action = :action "
                    + "and c.verifiedAt is null "
                    + "and c.invalidatedAt is null")
    int invalidateOpen(
            @Param("userId") UUID userId,
            @Param("familyId") UUID familyId,
            @Param("action") String action,
            @Param("now") OffsetDateTime now);

    /** Deletes a bounded batch of expired or invalidated challenges older than {@code cutoff}. */
    @Modifying
    @Query(
            value =
                    "DELETE FROM reauth_challenges WHERE id IN ("
                            + "SELECT id FROM reauth_challenges WHERE expires_at < :cutoff LIMIT :batchSize"
                            + ")",
            nativeQuery = true)
    int deleteExpiredBatch(
            @Param("cutoff") OffsetDateTime cutoff, @Param("batchSize") int batchSize);
}
