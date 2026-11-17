package kakeibo.contexts.identity.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Owns refresh-family generation, policy lifetimes, rollover, replay eligibility, and revocation decisions. */
public record RefreshTokenFamily(
        UUID id,
        UUID deviceId,
        UUID tokenId,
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
        Duration idleLifetime,
        Duration absoluteLifetime,
        Duration rolloverWindow) {

    /** Legacy compatibility constructor defaulting policy metadata to a standard 1d/7d session. */
    public RefreshTokenFamily(
            UUID id,
            UUID tokenId,
            int generation,
            Instant tokenExpiresAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            Instant consumedAt,
            Instant tokenRevokedAt,
            Instant familyRevokedAt) {
        this(
                id,
                id,
                tokenId,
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
                Duration.ofDays(1),
                Duration.ofDays(7),
                Duration.ZERO);
    }

    /** Starts a generation-zero standard family with idle expiry capped by its absolute lifetime. */
    public static RefreshTokenFamily start(
            UUID familyId, Instant now, Duration idleLifetime, Duration absoluteLifetime) {
        return start(familyId, familyId, now, SessionPolicy.standard(idleLifetime, absoluteLifetime));
    }

    /** Starts a generation-zero family bound to {@code deviceId} and its explicit {@link SessionPolicy}. */
    public static RefreshTokenFamily start(
            UUID familyId, UUID deviceId, Instant now, SessionPolicy policy) {
        Objects.requireNonNull(familyId, "Family ID is required");
        Objects.requireNonNull(deviceId, "Device ID is required");
        Objects.requireNonNull(now, "Current time is required");
        Objects.requireNonNull(policy, "Session policy is required");
        Instant absoluteExpiresAt = now.plus(policy.absoluteLifetime());
        Instant idleExpiresAt = min(now.plus(policy.idleLifetime()), absoluteExpiresAt);
        return new RefreshTokenFamily(
                familyId,
                deviceId,
                null,
                0,
                idleExpiresAt,
                idleExpiresAt,
                absoluteExpiresAt,
                null,
                null,
                null,
                null,
                null,
                policy.trusted(),
                policy.idleLifetime(),
                policy.absoluteLifetime(),
                policy.rolloverWindow());
    }

    /** Resolves the first applicable rotation branch in the stable security precedence order. */
    public RotationDecision rotationDecision(Instant now) {
        Objects.requireNonNull(now, "Current time is required");
        if (deviceRevokedAt != null) {
            return RotationDecision.FAMILY_REVOKED;
        }
        if (familyRevokedAt != null) {
            // A family superseded by rollover keeps replay eligibility for its last consumed token
            // so lost-response retries can recover the already-committed successor token set.
            if (successorFamilyId != null && consumedAt != null) {
                return RotationDecision.REPLAY_REQUIRED;
            }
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

    /** Returns whether an active foreground refresh sits inside the trusted rollover window. */
    public boolean shouldRollover(Instant now, RefreshPurpose purpose) {
        if (purpose != RefreshPurpose.FOREGROUND || !trusted) {
            return false;
        }
        if (rolloverWindow == null || rolloverWindow.isZero() || rolloverWindow.isNegative()) {
            return false;
        }
        if (!now.isBefore(absoluteExpiresAt)) {
            return false;
        }
        Duration remainingAbsolute = Duration.between(now, absoluteExpiresAt);
        return remainingAbsolute.compareTo(rolloverWindow) <= 0;
    }

    /** Computes the successor generation and capped idle deadline for an eligible foreground rotation. */
    public RotationTransition nextRotation(Instant now, Duration idleLifetimeOverride) {
        if (rotationDecision(now) != RotationDecision.ACTIVE) {
            throw new IllegalStateException("Refresh token family is not eligible for rotation");
        }
        requirePositive(idleLifetimeOverride, "Idle lifetime");
        return new RotationTransition(
                generation + 1,
                min(now.plus(idleLifetimeOverride), absoluteExpiresAt),
                false,
                absoluteExpiresAt);
    }

    /** Computes the next token/family state according to refresh purpose and persisted policy. */
    public RotationTransition nextRotation(Instant now, RefreshPurpose purpose) {
        Objects.requireNonNull(purpose, "Refresh purpose is required");
        if (rotationDecision(now) != RotationDecision.ACTIVE) {
            throw new IllegalStateException("Refresh token family is not eligible for rotation");
        }
        if (purpose == RefreshPurpose.BACKGROUND) {
            return new RotationTransition(generation + 1, idleExpiresAt, false, absoluteExpiresAt);
        }
        if (shouldRollover(now, purpose)) {
            Instant nextAbsoluteExpiresAt = now.plus(absoluteLifetime);
            Instant nextIdleExpiresAt = min(now.plus(idleLifetime), nextAbsoluteExpiresAt);
            return new RotationTransition(0, nextIdleExpiresAt, true, nextAbsoluteExpiresAt);
        }
        return new RotationTransition(
                generation + 1,
                min(now.plus(idleLifetime), absoluteExpiresAt),
                false,
                absoluteExpiresAt);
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
        return deviceRevokedAt == null && (familyRevokedAt == null || successorFamilyId != null);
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

    /** Generation, rollover flag, and expiry transition applied when persisting a successor token. */
    public record RotationTransition(
            int successorGeneration,
            Instant nextIdleExpiresAt,
            boolean rolledOver,
            Instant nextAbsoluteExpiresAt) {

        /** Convenience constructor for non-rollover token rotation tests. */
        public RotationTransition(int successorGeneration, Instant nextIdleExpiresAt) {
            this(successorGeneration, nextIdleExpiresAt, false, null);
        }
    }
}
