package kakeibo.contexts.identity.reauth.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persistence boundary for short-lived email challenges and single-use step-up proofs. */
public interface ReauthRepository {

    /** Invalidates prior open challenges for the same user, family, and action, then saves a new challenge. */
    UUID createChallenge(NewChallenge challenge);

    /** Finds and locks the latest unverified, non-invalidated challenge for verification. */
    Optional<LockedChallenge> lockLatestOpenChallenge(
            UUID userId, UUID familyId, String action, String targetHash);

    /** Persists incremented attempt count and optional invalidation timestamp after a failed guess. */
    void recordFailedAttempt(UUID challengeId, int attemptCount, Instant invalidatedAt);

    /** Marks a challenge verified upon code match. */
    void markChallengeVerified(UUID challengeId, Instant verifiedAt);

    /** Persists a hashed single-use step-up re-authentication proof. */
    void createProof(NewProof proof);

    /**
     * Atomically consumes an unused, unexpired proof matching owner, session family, action, and
     * target digest, returning {@code true} iff exactly one proof row was consumed.
     */
    boolean consumeValidProof(
            String proofHash,
            UUID userId,
            UUID familyId,
            String action,
            String targetHash,
            Instant now);

    /** Challenge creation parameters. */
    record NewChallenge(
            UUID userId,
            UUID familyId,
            String action,
            String targetHash,
            String codeHash,
            int maxAttempts,
            Instant createdAt,
            Instant expiresAt) {}

    /** Locked challenge state examined during verification. */
    record LockedChallenge(
            UUID id,
            UUID userId,
            UUID familyId,
            String action,
            String targetHash,
            String codeHash,
            int attemptCount,
            int maxAttempts,
            Instant expiresAt) {}

    /** Single-use re-authentication proof creation parameters. */
    record NewProof(
            UUID userId,
            UUID familyId,
            String action,
            String targetHash,
            String proofHash,
            String method,
            Instant createdAt,
            Instant expiresAt) {}
}
