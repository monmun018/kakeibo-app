package kakeibo.contexts.identity.auth.application;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Application persistence contract for locked refresh-family rotation, rollover, replay, and revocation. */
public interface RefreshTokenRepository {

    long STANDARD_IDLE_TTL_SECONDS = 86400L;
    long STANDARD_ABSOLUTE_TTL_SECONDS = 604800L;
    long STANDARD_ROLLOVER_WINDOW_SECONDS = 0L;
    String UNKNOWN_BROWSER = "Unknown browser";

    /** Finds refresh-token state by its raw bearer value. */
    Optional<RefreshTokenRecord> findByToken(String token);

    /** Persists refresh-token state, creating its backing family when absent. */
    void save(RefreshTokenRecord token);

    /** Removes refresh-token state identified by its raw bearer value when present. */
    void delete(String token);

    /**
     * Locks the owning device, token, and family in strict lock order for an exclusive rotation
     * decision.
     */
    Optional<LockedRefreshToken> lockByTokenHash(String tokenHash);

    /**
     * Atomically persists a successor token within the same family, consumes its parent, advances
     * family deadlines, and stores the exact encrypted replay response.
     */
    void commitRotation(RotationCommit rotation);

    /**
     * Atomically creates a successor family on the same device, revokes the superseded family,
     * consumes the parent token, issues the new generation-zero token, and stores encrypted replay.
     */
    void commitRollover(RolloverCommit rollover);

    /** Finds the encrypted idempotency replay associated with a consumed refresh token. */
    Optional<RotationReplay> findReplayByConsumedTokenId(UUID consumedTokenId);

    /** Returns whether a rolled-over successor family and its initial token are still active. */
    boolean isSuccessorFamilyAndInitialTokenActive(UUID successorFamilyId, Instant now);

    /**
     * Atomically revokes the device, all its active families, and all active tokens, and records
     * the corresponding security event.
     */
    void revokeFamily(FamilyRevocation revocation);

    /** Atomically persists a generation-zero device, family, and initial refresh token. */
    void createFamily(NewTokenFamily family);

    /** Lists active non-revoked, non-expired device sessions belonging to {@code userId}. */
    List<ActiveSessionRecord> findActiveSessions(UUID userId, Instant now);

    /** Resolves the stable device ID associated with a family owned by {@code userId}. */
    Optional<UUID> findDeviceIdForFamily(UUID userId, UUID familyId);

    /**
     * Locks and revokes a single device belonging to {@code userId}, returning the affected
     * families. An empty optional indicates there is no device for that owner.
     */
    Optional<List<UUID>> revokeDevice(
            UUID userId, UUID deviceId, Instant revokedAt, String reason, String correlationId);

    /** Revokes all active devices, families, and tokens belonging to {@code userId}. */
    int revokeAllUserSessions(
            UUID userId, Instant revokedAt, String reason, String correlationId, String eventType);

    /** Revokes all active trusted devices, families, and tokens across users for policy rollback. */
    int revokeAllTrustedSessions(Instant revokedAt, String reason, String correlationId);

    /** Appends a sanitized authentication security event. */
    void recordSecurityEvent(
            UUID userId,
            UUID familyId,
            String eventType,
            String reason,
            String correlationId,
            String metadata);

    /** Refresh-token state retained for repository operations. */
    record RefreshTokenRecord(
            UUID id,
            UUID userId,
            String token,
            UUID jti,
            OffsetDateTime expiresAt,
            boolean revoked,
            OffsetDateTime createdAt) {}

    /** Token, family, and device state obtained under pessimistic locks. */
    record LockedRefreshToken(
            UUID tokenId,
            UUID familyId,
            UUID deviceId,
            UUID userId,
            String email,
            String role,
            UUID jti,
            int generation,
            Instant tokenExpiresAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            Instant consumedAt,
            Instant tokenRevokedAt,
            Instant familyRevokedAt,
            Instant deviceRevokedAt,
            UUID successorFamilyId,
            boolean trusted,
            long idleTtlSeconds,
            long absoluteTtlSeconds,
            long rolloverWindowSeconds,
            String browserLabel) {

        /** Convenience constructor for legacy standard-policy unit-test fixtures. */
        public LockedRefreshToken(
                UUID tokenId,
                UUID familyId,
                UUID userId,
                String email,
                String role,
                UUID jti,
                int generation,
                Instant tokenExpiresAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt,
                Instant consumedAt,
                Instant tokenRevokedAt,
                Instant familyRevokedAt) {
            this(
                    tokenId,
                    familyId,
                    familyId,
                    userId,
                    email,
                    role,
                    jti,
                    generation,
                    tokenExpiresAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    consumedAt,
                    tokenRevokedAt,
                    familyRevokedAt,
                    null,
                    null,
                    false,
                    STANDARD_IDLE_TTL_SECONDS,
                    STANDARD_ABSOLUTE_TTL_SECONDS,
                    STANDARD_ROLLOVER_WINDOW_SECONDS,
                    UNKNOWN_BROWSER);
        }
    }

    /** Atomic successor, consumption, family-expiry, and encrypted replay write. */
    record RotationCommit(
            UUID parentTokenId,
            UUID familyId,
            String successorTokenHash,
            UUID successorJti,
            int successorGeneration,
            Instant successorExpiresAt,
            Instant parentConsumedAt,
            Instant familyIdleExpiresAt,
            Instant familyAbsoluteExpiresAt,
            UUID requestId,
            String replayKeyVersion,
            byte[] replayNonce,
            byte[] replayCiphertext,
            Instant replayExpiresAt,
            boolean updateLastActive,
            String correlationId) {

        /** Convenience constructor defaulting foreground activity update to true. */
        public RotationCommit(
                UUID parentTokenId,
                UUID familyId,
                String successorTokenHash,
                UUID successorJti,
                int successorGeneration,
                Instant successorExpiresAt,
                Instant parentConsumedAt,
                Instant familyIdleExpiresAt,
                Instant familyAbsoluteExpiresAt,
                UUID requestId,
                String replayKeyVersion,
                byte[] replayNonce,
                byte[] replayCiphertext,
                Instant replayExpiresAt) {
            this(
                    parentTokenId,
                    familyId,
                    successorTokenHash,
                    successorJti,
                    successorGeneration,
                    successorExpiresAt,
                    parentConsumedAt,
                    familyIdleExpiresAt,
                    familyAbsoluteExpiresAt,
                    requestId,
                    replayKeyVersion,
                    replayNonce,
                    replayCiphertext,
                    replayExpiresAt,
                    true,
                    null);
        }
    }

    /** Atomic successor-family creation, old-family retirement, token issuance, and replay write. */
    record RolloverCommit(
            UUID parentTokenId,
            UUID oldFamilyId,
            UUID newFamilyId,
            UUID deviceId,
            UUID userId,
            boolean trusted,
            long idleTtlSeconds,
            long absoluteTtlSeconds,
            long rolloverWindowSeconds,
            String browserLabel,
            String successorTokenHash,
            UUID successorJti,
            Instant parentConsumedAt,
            Instant newIdleExpiresAt,
            Instant newAbsoluteExpiresAt,
            UUID requestId,
            String replayKeyVersion,
            byte[] replayNonce,
            byte[] replayCiphertext,
            Instant replayExpiresAt,
            String correlationId) {}

    /** Encrypted prior response available for idempotent rotation replay. */
    record RotationReplay(
            UUID requestId,
            UUID consumedTokenId,
            UUID familyId,
            String keyVersion,
            byte[] nonce,
            byte[] ciphertext,
            Instant expiresAt) {}

    /** Family/device revocation and security-event metadata persisted together. */
    record FamilyRevocation(
            UUID familyId,
            Instant revokedAt,
            String reason,
            String correlationId,
            String eventType) {}

    /** Generation-zero device, family, and token state persisted on authentication. */
    record NewTokenFamily(
            UUID familyId,
            UUID deviceId,
            UUID userId,
            String tokenHash,
            UUID jti,
            int generation,
            Instant createdAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            boolean trusted,
            long idleTtlSeconds,
            long absoluteTtlSeconds,
            long rolloverWindowSeconds,
            String browserLabel,
            String correlationId) {

        /** Convenience constructor for legacy standard-policy unit tests. */
        public NewTokenFamily(
                UUID familyId,
                UUID userId,
                String tokenHash,
                UUID jti,
                int generation,
                Instant createdAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt) {
            this(
                    familyId,
                    familyId,
                    userId,
                    tokenHash,
                    jti,
                    generation,
                    createdAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    false,
                    STANDARD_IDLE_TTL_SECONDS,
                    STANDARD_ABSOLUTE_TTL_SECONDS,
                    STANDARD_ROLLOVER_WINDOW_SECONDS,
                    UNKNOWN_BROWSER,
                    null);
        }
    }

    /** Active device session metadata projected for user session management. */
    record ActiveSessionRecord(
            UUID deviceId,
            UUID familyId,
            boolean trusted,
            String browserLabel,
            Instant createdAt,
            Instant lastActiveAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {}
}
