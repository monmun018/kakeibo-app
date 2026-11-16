package kakeibo.contexts.identity.reauth.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.infrastructure.persistence.RefreshTokenFamilyJpaRepository;
import kakeibo.contexts.identity.reauth.application.ReauthRepository;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import org.springframework.stereotype.Component;

/** JPA adapter managing step-up re-authentication challenges and atomic single-use proofs. */
@Component
public class JpaReauthRepository implements ReauthRepository {

    private final ReauthChallengeJpaRepository challenges;
    private final ReauthProofJpaRepository proofs;
    private final UserJpaRepository users;
    private final RefreshTokenFamilyJpaRepository families;

    /** Creates the repository adapter with JPA collaborators. */
    public JpaReauthRepository(
            ReauthChallengeJpaRepository challenges,
            ReauthProofJpaRepository proofs,
            UserJpaRepository users,
            RefreshTokenFamilyJpaRepository families) {
        this.challenges = challenges;
        this.proofs = proofs;
        this.users = users;
        this.families = families;
    }

    @Override
    public UUID createChallenge(NewChallenge challenge) {
        OffsetDateTime createdAt = at(challenge.createdAt());
        challenges.invalidateOpen(
                challenge.userId(), challenge.familyId(), challenge.action(), createdAt);

        ReauthChallengeEntity entity = new ReauthChallengeEntity();
        entity.setUser(users.getReferenceById(challenge.userId()));
        entity.setFamily(families.getReferenceById(challenge.familyId()));
        entity.setAction(challenge.action());
        entity.setTargetHash(challenge.targetHash());
        entity.setCodeHash(challenge.codeHash());
        entity.setAttemptCount(0);
        entity.setMaxAttempts(challenge.maxAttempts());
        entity.setCreatedAt(createdAt);
        entity.setExpiresAt(at(challenge.expiresAt()));
        return challenges.save(entity).getId();
    }

    @Override
    public Optional<LockedChallenge> lockLatestOpenChallenge(
            UUID userId, UUID familyId, String action, String targetHash) {
        return challenges
                .findLatestOpenForUpdate(userId, familyId, action, targetHash)
                .map(
                        entity ->
                                new LockedChallenge(
                                        entity.getId(),
                                        entity.getUser().getId(),
                                        entity.getFamily().getId(),
                                        entity.getAction(),
                                        entity.getTargetHash(),
                                        entity.getCodeHash(),
                                        entity.getAttemptCount(),
                                        entity.getMaxAttempts(),
                                        entity.getExpiresAt().toInstant()));
    }

    @Override
    public void recordFailedAttempt(UUID challengeId, int attemptCount, Instant invalidatedAt) {
        challenges
                .findById(challengeId)
                .ifPresent(
                        entity -> {
                            entity.setAttemptCount(attemptCount);
                            if (invalidatedAt != null) {
                                entity.setInvalidatedAt(at(invalidatedAt));
                            }
                            challenges.save(entity);
                        });
    }

    @Override
    public void markChallengeVerified(UUID challengeId, Instant verifiedAt) {
        challenges
                .findById(challengeId)
                .ifPresent(
                        entity -> {
                            entity.setVerifiedAt(at(verifiedAt));
                            challenges.save(entity);
                        });
    }

    @Override
    public void createProof(NewProof proof) {
        ReauthProofEntity entity = new ReauthProofEntity();
        entity.setUser(users.getReferenceById(proof.userId()));
        entity.setFamily(families.getReferenceById(proof.familyId()));
        entity.setAction(proof.action());
        entity.setTargetHash(proof.targetHash());
        entity.setProofHash(proof.proofHash());
        entity.setMethod(proof.method());
        entity.setCreatedAt(at(proof.createdAt()));
        entity.setExpiresAt(at(proof.expiresAt()));
        proofs.save(entity);
    }

    @Override
    public boolean consumeValidProof(
            String proofHash,
            UUID userId,
            UUID familyId,
            String action,
            String targetHash,
            Instant now) {
        return proofs.consumeValidProof(
                        proofHash, userId, familyId, action, targetHash, at(now))
                == 1;
    }

    private static OffsetDateTime at(Instant value) {
        return OffsetDateTime.ofInstant(value, ZoneOffset.UTC);
    }
}
