package kakeibo.contexts.identity.auth.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** Application persistence contract for locked refresh-family rotation and exact replay storage. */
public interface RefreshTokenRepository {

    /** Finds refresh-token state by its raw bearer value. */
    Optional<RefreshTokenRecord> findByToken(String token);

    /** Persists refresh-token state, creating its backing family when absent. */
    void save(RefreshTokenRecord token);

    /** Removes refresh-token state identified by its raw bearer value when present. */
    void delete(String token);

    /**
     * Locks the token and its family for an exclusive rotation decision.
     *
     * <p>The returned snapshot must remain protected until the surrounding transaction completes.
     */
    Optional<LockedRefreshToken> lockByTokenHash(String tokenHash);

    /**
     * Atomically persists a successor token, consumes its parent, advances family expiry, and stores
     * the exact encrypted replay response.
     */
    void commitRotation(RotationCommit rotation);

    /** Finds the encrypted idempotency replay associated with a consumed refresh token. */
    Optional<RotationReplay> findReplayByConsumedTokenId(UUID consumedTokenId);

    /**
     * Atomically revokes a family and its active tokens and records the corresponding security event.
     */
    void revokeFamily(FamilyRevocation revocation);

    /** Atomically persists a generation-zero family and its initial refresh token. */
    void createFamily(NewTokenFamily family);

    /** Refresh-token state retained for repository operations. */
    record RefreshTokenRecord(
            UUID id,
            UUID userId,
            String token,
            UUID jti,
            OffsetDateTime expiresAt,
            boolean revoked,
            OffsetDateTime createdAt) {}

    /** Token and family state obtained under pessimistic locks. */
    record LockedRefreshToken(
            UUID tokenId,
            UUID familyId,
            UUID userId,
            String email,
            String role,
            UUID jti,
            int generation,
            java.time.Instant tokenExpiresAt,
            java.time.Instant idleExpiresAt,
            java.time.Instant absoluteExpiresAt,
            java.time.Instant consumedAt,
            java.time.Instant tokenRevokedAt,
            java.time.Instant familyRevokedAt) {}

    /** Atomic successor, consumption, family-expiry, and encrypted replay write. */
    record RotationCommit(
            UUID parentTokenId,
            UUID familyId,
            String successorTokenHash,
            UUID successorJti,
            int successorGeneration,
            java.time.Instant successorExpiresAt,
            java.time.Instant parentConsumedAt,
            java.time.Instant familyIdleExpiresAt,
            java.time.Instant familyAbsoluteExpiresAt,
            UUID requestId,
            String replayKeyVersion,
            byte[] replayNonce,
            byte[] replayCiphertext,
            java.time.Instant replayExpiresAt) {}

    /** Encrypted prior response available for idempotent rotation replay. */
    record RotationReplay(
            UUID requestId,
            UUID consumedTokenId,
            UUID familyId,
            String keyVersion,
            byte[] nonce,
            byte[] ciphertext,
            java.time.Instant expiresAt) {}

    /** Family revocation and security-event metadata persisted together. */
    record FamilyRevocation(
            UUID familyId,
            java.time.Instant revokedAt,
            String reason,
            String correlationId,
            String eventType) {}

    /** Generation-zero family and token state persisted on successful authentication. */
    record NewTokenFamily(
            UUID familyId,
            UUID userId,
            String tokenHash,
            UUID jti,
            int generation,
            java.time.Instant createdAt,
            java.time.Instant idleExpiresAt,
            java.time.Instant absoluteExpiresAt) {}
}
