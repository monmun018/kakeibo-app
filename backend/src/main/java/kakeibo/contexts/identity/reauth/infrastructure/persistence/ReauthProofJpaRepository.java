package kakeibo.contexts.identity.reauth.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for single-use step-up re-authentication proofs. */
public interface ReauthProofJpaRepository extends JpaRepository<ReauthProofEntity, UUID> {

    /**
     * Atomically marks an active, unconsumed proof as consumed iff its owner, session family,
     * action, target digest, and expiry all match.
     */
    @Modifying
    @Query(
            "update ReauthProofEntity p set p.consumedAt = :now "
                    + "where p.proofHash = :proofHash "
                    + "and p.user.id = :userId "
                    + "and p.family.id = :familyId "
                    + "and p.action = :action "
                    + "and p.targetHash = :targetHash "
                    + "and p.consumedAt is null "
                    + "and p.expiresAt > :now "
                    + "and p.family.revokedAt is null "
                    + "and p.family.device.revokedAt is null")
    int consumeValidProof(
            @Param("proofHash") String proofHash,
            @Param("userId") UUID userId,
            @Param("familyId") UUID familyId,
            @Param("action") String action,
            @Param("targetHash") String targetHash,
            @Param("now") OffsetDateTime now);

    /** Deletes a bounded batch of proofs whose expiry precedes {@code cutoff}. */
    @Modifying
    @Query(
            value =
                    "DELETE FROM reauth_proofs WHERE id IN ("
                            + "SELECT id FROM reauth_proofs WHERE expires_at < :cutoff LIMIT :batchSize"
                            + ")",
            nativeQuery = true)
    int deleteExpiredBatch(
            @Param("cutoff") OffsetDateTime cutoff, @Param("batchSize") int batchSize);
}
