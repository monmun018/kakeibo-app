package kakeibo.contexts.identity.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Owns refresh-family generation, expiry, replay eligibility, and revocation state decisions. */
public record RefreshTokenFamily(
        UUID id,
        UUID tokenId,
        int generation,
        Instant tokenExpiresAt,
        Instant idleExpiresAt,
        Instant absoluteExpiresAt,
        Instant consumedAt,
        Instant tokenRevokedAt,
        Instant familyRevokedAt) {

    /** Starts a generation-zero family with idle expiry capped by its absolute lifetime. */
    public static RefreshTokenFamily start(
            UUID familyId, Instant now, Duration idleLifetime, Duration absoluteLifetime) {
        Objects.requireNonNull(familyId, "Family ID is required");
        Objects.requireNonNull(now, "Current time is required");
        requirePositive(idleLifetime, "Idle lifetime");
        requirePositive(absoluteLifetime, "Absolute lifetime");
        Instant absoluteExpiresAt = now.plus(absoluteLifetime);
        Instant idleExpiresAt = min(now.plus(idleLifetime), absoluteExpiresAt);
        return new RefreshTokenFamily(
                familyId, null, 0, idleExpiresAt, idleExpiresAt, absoluteExpiresAt, null, null, null);
    }

    /** Resolves the first applicable rotation branch in the stable security precedence order. */
    public RotationDecision rotationDecision(Instant now) {
        Objects.requireNonNull(now, "Current time is required");
        if (familyRevokedAt != null) {
            return RotationDecision.FAMILY_REVOKED;
        }
        if (consumedAt != null) {
            return RotationDecision.REPLAY_REQUIRED;
        }
        if (tokenRevokedAt != null) {
            return RotationDecision.TOKEN_REVOKED;
        }
        if (!now.isBefore(absoluteExpiresAt)) {
            return RotationDecision.ABSOLUTE_EXPIRED;
        }
        if (!now.isBefore(idleExpiresAt) || !now.isBefore(tokenExpiresAt)) {
            return RotationDecision.IDLE_EXPIRED;
        }
        return RotationDecision.ACTIVE;
    }

    /** Computes the successor generation and capped idle deadline for an eligible rotation. */
    public RotationTransition nextRotation(Instant now, Duration idleLifetime) {
        if (rotationDecision(now) != RotationDecision.ACTIVE) {
            throw new IllegalStateException("Refresh token family is not eligible for rotation");
        }
        requirePositive(idleLifetime, "Idle lifetime");
        return new RotationTransition(generation + 1, min(now.plus(idleLifetime), absoluteExpiresAt));
    }

    /** Resolves whether a persisted replay can return the prior response for this token. */
    public ReplayDecision replayDecision(UUID requestId, Optional<Replay> maybeReplay, Instant now) {
        Objects.requireNonNull(requestId, "Rotation request ID is required");
        Objects.requireNonNull(maybeReplay, "Replay is required");
        Objects.requireNonNull(now, "Current time is required");
        if (maybeReplay.isEmpty()) {
            return ReplayDecision.MISSING;
        }
        Replay replay = maybeReplay.get();
        if (!id.equals(replay.familyId()) || !tokenId.equals(replay.consumedTokenId())) {
            return ReplayDecision.MISMATCH;
        }
        if (!requestId.equals(replay.requestId())) {
            return ReplayDecision.REQUEST_MISMATCH;
        }
        if (!now.isBefore(replay.expiresAt())) {
            return ReplayDecision.EXPIRED;
        }
        return ReplayDecision.ELIGIBLE;
    }

    /** Returns whether a new revocation transition would change family state. */
    public boolean canRevoke() {
        return familyRevokedAt == null;
    }

    private static Instant min(Instant left, Instant right) {
        return left.isBefore(right) ? left : right;
    }

    /** Rejects non-positive lifetimes before they can create an immediately ineligible family. */
    private static void requirePositive(Duration duration, String label) {
        Objects.requireNonNull(duration, label + " is required");
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException(label + " must be positive");
        }
    }

    /** Rotation branch selected from locked token-family state. */
    public enum RotationDecision {
        FAMILY_REVOKED,
        REPLAY_REQUIRED,
        TOKEN_REVOKED,
        ABSOLUTE_EXPIRED,
        IDLE_EXPIRED,
        ACTIVE
    }

    /** Replay eligibility outcome selected from the consumed token and stored replay. */
    public enum ReplayDecision {
        MISSING,
        MISMATCH,
        REQUEST_MISMATCH,
        EXPIRED,
        ELIGIBLE
    }

    /** State required to validate an idempotent replay against this family. */
    public record Replay(UUID requestId, UUID familyId, UUID consumedTokenId, Instant expiresAt) {}

    /** Generation and expiry transition applied when persisting a successor token. */
    public record RotationTransition(int successorGeneration, Instant nextIdleExpiresAt) {}
}
