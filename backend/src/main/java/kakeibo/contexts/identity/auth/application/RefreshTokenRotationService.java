package kakeibo.contexts.identity.auth.application;

import io.jsonwebtoken.Claims;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.FamilyRevocation;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.LockedRefreshToken;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.NewTokenFamily;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RolloverCommit;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationCommit;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationReplay;
import kakeibo.contexts.identity.auth.domain.BrowserLabelResolver;
import kakeibo.contexts.identity.auth.domain.RefreshPurpose;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.Replay;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.ReplayDecision;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.RotationDecision;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.RotationTransition;
import kakeibo.contexts.identity.auth.domain.SessionPolicy;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.security.JwtService;
import kakeibo.platform.security.SessionRevokedEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Coordinates refresh-token locking, policy-based rotation/rollover, cryptography, persistence,
 * security events, and transactions.
 */
@Service
public class RefreshTokenRotationService {

    private final RefreshTokenRepository store;
    private final RefreshTokenHasher hasher;
    private final RefreshReplayCipher replayCipher;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration idleLifetime;
    private final Duration absoluteLifetime;
    private final Duration trustedIdleLifetime;
    private final Duration trustedAbsoluteLifetime;
    private final Duration trustedRolloverWindow;
    private final Duration replayTtl;
    private final boolean trustedDeviceEnabled;

    /** Creates the production rotation service from configured standard and trusted lifetimes. */
    @Autowired
    public RefreshTokenRotationService(
            RefreshTokenRepository store,
            RefreshTokenHasher hasher,
            RefreshReplayCipher replayCipher,
            JwtService jwtService,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.security.refresh-token.idle-expiration-seconds}") long idleLifetimeSeconds,
            @Value("${app.security.refresh-token.absolute-expiration-seconds}")
                    long absoluteLifetimeSeconds,
            @Value("${app.security.refresh-token.trusted-idle-expiration-seconds:2592000}")
                    long trustedIdleLifetimeSeconds,
            @Value("${app.security.refresh-token.trusted-absolute-expiration-seconds:7776000}")
                    long trustedAbsoluteLifetimeSeconds,
            @Value("${app.security.refresh-token.trusted-rollover-window-seconds:2592000}")
                    long trustedRolloverWindowSeconds,
            @Value("${app.security.refresh-token.replay-ttl-seconds}") long replayTtlSeconds,
            @Value("${app.security.trusted-device.enabled:true}") boolean trustedDeviceEnabled) {
        this(
                store,
                hasher,
                replayCipher,
                jwtService,
                objectMapper,
                eventPublisher,
                Clock.systemUTC(),
                Duration.ofSeconds(idleLifetimeSeconds),
                Duration.ofSeconds(absoluteLifetimeSeconds),
                Duration.ofSeconds(trustedIdleLifetimeSeconds),
                Duration.ofSeconds(trustedAbsoluteLifetimeSeconds),
                Duration.ofSeconds(trustedRolloverWindowSeconds),
                Duration.ofSeconds(replayTtlSeconds),
                trustedDeviceEnabled);
    }

    /** Legacy 9-arg test constructor retaining standard-policy defaults for unit tests. */
    RefreshTokenRotationService(
            RefreshTokenRepository store,
            RefreshTokenHasher hasher,
            RefreshReplayCipher replayCipher,
            JwtService jwtService,
            ObjectMapper objectMapper,
            Clock clock,
            Duration idleLifetime,
            Duration absoluteLifetime,
            Duration replayTtl) {
        this(
                store,
                hasher,
                replayCipher,
                jwtService,
                objectMapper,
                null,
                clock,
                idleLifetime,
                absoluteLifetime,
                Duration.ofDays(30),
                Duration.ofDays(90),
                Duration.ofDays(30),
                replayTtl,
                true);
    }

    /** Creates a rotation service with explicit clock, policies, and publisher for deterministic tests. */
    RefreshTokenRotationService(
            RefreshTokenRepository store,
            RefreshTokenHasher hasher,
            RefreshReplayCipher replayCipher,
            JwtService jwtService,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher,
            Clock clock,
            Duration idleLifetime,
            Duration absoluteLifetime,
            Duration trustedIdleLifetime,
            Duration trustedAbsoluteLifetime,
            Duration trustedRolloverWindow,
            Duration replayTtl,
            boolean trustedDeviceEnabled) {
        this.store = store;
        this.hasher = hasher;
        this.replayCipher = replayCipher;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.idleLifetime = requirePositive(idleLifetime, "Idle lifetime");
        this.absoluteLifetime = requirePositive(absoluteLifetime, "Absolute lifetime");
        this.trustedIdleLifetime = requirePositive(trustedIdleLifetime, "Trusted idle lifetime");
        this.trustedAbsoluteLifetime =
                requirePositive(trustedAbsoluteLifetime, "Trusted absolute lifetime");
        this.trustedRolloverWindow = requireNonNegative(trustedRolloverWindow, "Trusted rollover window");
        this.replayTtl = requirePositive(replayTtl, "Replay TTL");
        this.trustedDeviceEnabled = trustedDeviceEnabled;
    }

    /** Rotates a locked token in foreground mode or returns its exact eligible idempotent replay. */
    @Transactional(noRollbackFor = RefreshGrantException.class)
    public IssuedTokenSet rotate(String rawToken, UUID rotationRequestId, String correlationId) {
        return rotate(rawToken, rotationRequestId, correlationId, RefreshPurpose.FOREGROUND);
    }

    /**
     * Rotates or rolls over a locked token according to {@code purpose} and persisted family policy,
     * or returns its exact eligible idempotent replay.
     */
    @Transactional(noRollbackFor = RefreshGrantException.class)
    public IssuedTokenSet rotate(
            String rawToken,
            UUID rotationRequestId,
            String correlationId,
            RefreshPurpose purpose) {
        if (rotationRequestId == null) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Rotation request ID is required");
        }
        RefreshPurpose effectivePurpose = purpose != null ? purpose : RefreshPurpose.FOREGROUND;
        LockedRefreshToken parent =
                store
                        .lockByTokenHash(hashSafely(rawToken))
                        .orElseThrow(
                                () -> grant(RefreshGrantException.Code.INVALID_GRANT, "Refresh grant is invalid"));
        validateClaims(parseClaims(rawToken), parent);

        Instant now = clock.instant();
        RefreshTokenFamily family = toFamily(parent);
        RotationDecision decision = family.rotationDecision(now);
        if (decision == RotationDecision.FAMILY_REVOKED) {
            throw grant(RefreshGrantException.Code.FAMILY_REVOKED, "Refresh token family is revoked");
        }
        if (decision == RotationDecision.REPLAY_REQUIRED) {
            return replayOrRevoke(parent, family, rotationRequestId, correlationId, now);
        }
        if (decision != RotationDecision.ACTIVE) {
            throw ineligibleRotation(parent, decision, correlationId, now);
        }

        RotationTransition transition = family.nextRotation(now, effectivePurpose);
        if (transition.rolledOver()) {
            return commitRolloverTransition(parent, transition, rotationRequestId, correlationId, now);
        }
        return commitSameFamilyRotation(
                parent, transition, effectivePurpose, rotationRequestId, correlationId, now);
    }

    /** Creates generation zero with the standard non-persistent session policy. */
    @Transactional
    public IssuedTokenSet createFamily(IdentityUser user) {
        return createFamily(user, false, null, null);
    }

    /**
     * Creates a new device record, generation-zero family, and initial token pair using either the
     * trusted-device policy (when enabled and requested) or the standard browser session policy.
     */
    @Transactional
    public IssuedTokenSet createFamily(
            IdentityUser user, boolean trustedRequested, String browserLabel, String correlationId) {
        Objects.requireNonNull(user, "Identity user is required");
        Instant now = clock.instant();
        boolean effectiveTrusted = trustedDeviceEnabled && trustedRequested;
        SessionPolicy policy =
                effectiveTrusted
                        ? SessionPolicy.trusted(
                                trustedIdleLifetime, trustedAbsoluteLifetime, trustedRolloverWindow)
                        : SessionPolicy.standard(idleLifetime, absoluteLifetime);

        UUID familyId = UuidGenerator.nextUuid();
        UUID deviceId = UuidGenerator.nextUuid();
        String resolvedBrowserLabel = BrowserLabelResolver.resolve(browserLabel, null);
        RefreshTokenFamily family = RefreshTokenFamily.start(familyId, deviceId, now, policy);
        UUID jti = UuidGenerator.nextUuid();

        Instant accessCap = min(family.idleExpiresAt(), family.absoluteExpiresAt());
        String accessToken =
                jwtService.generateAccessToken(
                        user.id(), user.email(), user.role(), family.id(), accessCap);
        String refreshToken =
                jwtService.generateRefreshToken(
                        user.id(),
                        user.email(),
                        user.role(),
                        jti,
                        family.id(),
                        family.generation(),
                        family.idleExpiresAt());
        store.createFamily(
                new NewTokenFamily(
                        family.id(),
                        deviceId,
                        user.id(),
                        hasher.hash(refreshToken),
                        jti,
                        family.generation(),
                        now,
                        family.idleExpiresAt(),
                        family.absoluteExpiresAt(),
                        policy.trusted(),
                        policy.idleLifetime().toSeconds(),
                        policy.absoluteLifetime().toSeconds(),
                        policy.rolloverWindow().toSeconds(),
                        resolvedBrowserLabel,
                        correlationId));
        return new IssuedTokenSet(
                user.id(),
                accessToken,
                refreshToken,
                "Bearer",
                family.id(),
                family.generation(),
                jwtService.parseAccessClaims(accessToken).getExpiration().toInstant(),
                family.idleExpiresAt(),
                family.absoluteExpiresAt(),
                deviceId,
                policy.trusted(),
                false);
    }

    /** Revokes the device and family identified by a non-empty raw token when still active. */
    @Transactional(noRollbackFor = RefreshGrantException.class)
    public void revokeFamily(String rawToken, String reason, String correlationId) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        store
                .lockByTokenHash(hashSafely(rawToken))
                .ifPresent(
                        token -> {
                            RefreshTokenFamily family = toFamily(token);
                            if (family.canRevoke()) {
                                store.revokeFamily(
                                        new FamilyRevocation(
                                                family.id(),
                                                clock.instant(),
                                                reason,
                                                correlationId,
                                                "refresh_family_revoked"));
                                publishRevoked(token.userId(), null);
                            }
                        });
    }

    private IssuedTokenSet commitSameFamilyRotation(
            LockedRefreshToken parent,
            RotationTransition transition,
            RefreshPurpose purpose,
            UUID rotationRequestId,
            String correlationId,
            Instant now) {
        Instant nextIdleExpiry = transition.nextIdleExpiresAt();
        UUID successorJti = UuidGenerator.nextUuid();
        int successorGeneration = transition.successorGeneration();
        Instant accessCap = min(nextIdleExpiry, parent.absoluteExpiresAt());
        String accessToken =
                jwtService.generateAccessToken(
                        parent.userId(), parent.email(), parent.role(), parent.familyId(), accessCap);
        String refreshToken =
                jwtService.generateRefreshToken(
                        parent.userId(),
                        parent.email(),
                        parent.role(),
                        successorJti,
                        parent.familyId(),
                        successorGeneration,
                        nextIdleExpiry);
        Instant accessExpiresAt = jwtService.parseAccessClaims(accessToken).getExpiration().toInstant();
        IssuedTokenSet issued =
                new IssuedTokenSet(
                        parent.userId(),
                        accessToken,
                        refreshToken,
                        "Bearer",
                        parent.familyId(),
                        successorGeneration,
                        accessExpiresAt,
                        nextIdleExpiry,
                        parent.absoluteExpiresAt(),
                        parent.deviceId(),
                        parent.trusted(),
                        false);

        RefreshReplayCipher.EncryptedReplay encrypted = encryptReplay(rotationRequestId, parent, issued);
        store.commitRotation(
                new RotationCommit(
                        parent.tokenId(),
                        parent.familyId(),
                        hasher.hash(refreshToken),
                        successorJti,
                        successorGeneration,
                        nextIdleExpiry,
                        now,
                        nextIdleExpiry,
                        parent.absoluteExpiresAt(),
                        rotationRequestId,
                        encrypted.keyVersion(),
                        Base64.getDecoder().decode(encrypted.nonce()),
                        Base64.getDecoder().decode(encrypted.ciphertext()),
                        now.plus(replayTtl),
                        purpose == RefreshPurpose.FOREGROUND,
                        correlationId));
        return issued;
    }

    private IssuedTokenSet commitRolloverTransition(
            LockedRefreshToken parent,
            RotationTransition transition,
            UUID rotationRequestId,
            String correlationId,
            Instant now) {
        UUID newFamilyId = UuidGenerator.nextUuid();
        UUID successorJti = UuidGenerator.nextUuid();
        Instant nextIdleExpiry = transition.nextIdleExpiresAt();
        Instant nextAbsoluteExpiry = transition.nextAbsoluteExpiresAt();
        Instant accessCap = min(nextIdleExpiry, nextAbsoluteExpiry);

        String accessToken =
                jwtService.generateAccessToken(
                        parent.userId(), parent.email(), parent.role(), newFamilyId, accessCap);
        String refreshToken =
                jwtService.generateRefreshToken(
                        parent.userId(),
                        parent.email(),
                        parent.role(),
                        successorJti,
                        newFamilyId,
                        0,
                        nextIdleExpiry);
        Instant accessExpiresAt = jwtService.parseAccessClaims(accessToken).getExpiration().toInstant();
        IssuedTokenSet issued =
                new IssuedTokenSet(
                        parent.userId(),
                        accessToken,
                        refreshToken,
                        "Bearer",
                        newFamilyId,
                        0,
                        accessExpiresAt,
                        nextIdleExpiry,
                        nextAbsoluteExpiry,
                        parent.deviceId(),
                        parent.trusted(),
                        true);

        RefreshReplayCipher.EncryptedReplay encrypted = encryptReplay(rotationRequestId, parent, issued);
        store.commitRollover(
                new RolloverCommit(
                        parent.tokenId(),
                        parent.familyId(),
                        newFamilyId,
                        parent.deviceId(),
                        parent.userId(),
                        parent.trusted(),
                        parent.idleTtlSeconds(),
                        parent.absoluteTtlSeconds(),
                        parent.rolloverWindowSeconds(),
                        parent.browserLabel(),
                        hasher.hash(refreshToken),
                        successorJti,
                        now,
                        nextIdleExpiry,
                        nextAbsoluteExpiry,
                        rotationRequestId,
                        encrypted.keyVersion(),
                        Base64.getDecoder().decode(encrypted.nonce()),
                        Base64.getDecoder().decode(encrypted.ciphertext()),
                        now.plus(replayTtl),
                        correlationId));
        return issued;
    }

    /**
     * Returns an eligible exact replay or revokes the device/family with the matching stable grant error.
     */
    private IssuedTokenSet replayOrRevoke(
            LockedRefreshToken parent,
            RefreshTokenFamily family,
            UUID rotationRequestId,
            String correlationId,
            Instant now) {
        Optional<RotationReplay> storedReplay = store.findReplayByConsumedTokenId(parent.tokenId());
        ReplayDecision decision =
                family.replayDecision(
                        rotationRequestId,
                        storedReplay.map(
                                replay ->
                                        new Replay(
                                                replay.requestId(),
                                                replay.familyId(),
                                                replay.consumedTokenId(),
                                                replay.expiresAt())),
                        now);
        if (decision != ReplayDecision.ELIGIBLE) {
            throw ineligibleReplay(parent, decision, correlationId, now);
        }
        // If this consumed token triggered a rollover to a successor family, verify the successor
        // family and its initial token are still valid before replaying its credentials.
        if (family.successorFamilyId() != null
                && !store.isSuccessorFamilyAndInitialTokenActive(family.successorFamilyId(), now)) {
            throw grant(RefreshGrantException.Code.FAMILY_REVOKED, "Refresh token family is revoked");
        }
        RotationReplay replay = storedReplay.orElseThrow();
        try {
            byte[] plaintext =
                    replayCipher.decrypt(
                            replay.requestId(),
                            replay.consumedTokenId(),
                            replay.familyId(),
                            new RefreshReplayCipher.EncryptedReplay(
                                    replay.keyVersion(),
                                    Base64.getEncoder().encodeToString(replay.nonce()),
                                    Base64.getEncoder().encodeToString(replay.ciphertext())));
            return objectMapper.readValue(plaintext, IssuedTokenSet.class);
        } catch (Exception exception) {
            throw revokeAndGrant(
                    parent,
                    now,
                    "rotation_replay_unreadable",
                    correlationId,
                    "refresh_rotation_conflict",
                    RefreshGrantException.Code.ROTATION_CONFLICT,
                    "Refresh rotation replay is unreadable");
        }
    }

    /** Maps a terminal rotation decision to its family/device revocation and stable grant failure. */
    private RefreshGrantException ineligibleRotation(
            LockedRefreshToken parent, RotationDecision decision, String correlationId, Instant now) {
        return switch (decision) {
            case TOKEN_REVOKED ->
                revokeAndGrant(
                        parent,
                        now,
                        "token_revoked",
                        correlationId,
                        "refresh_token_reuse_detected",
                        RefreshGrantException.Code.TOKEN_REUSE_DETECTED,
                        "Refresh token reuse detected");
            case ABSOLUTE_EXPIRED ->
                revokeAndGrant(
                        parent,
                        now,
                        "absolute_expired",
                        correlationId,
                        "refresh_family_absolute_expired",
                        RefreshGrantException.Code.SESSION_ABSOLUTE_EXPIRED,
                        "Refresh session absolute lifetime expired");
            case IDLE_EXPIRED ->
                revokeAndGrant(
                        parent,
                        now,
                        "idle_expired",
                        correlationId,
                        "refresh_family_idle_expired",
                        RefreshGrantException.Code.SESSION_IDLE_EXPIRED,
                        "Refresh session idle lifetime expired");
            default ->
                throw new IllegalStateException("Unexpected refresh rotation decision: " + decision);
        };
    }

    /** Maps an ineligible replay decision to its family/device revocation and stable grant failure. */
    private RefreshGrantException ineligibleReplay(
            LockedRefreshToken parent, ReplayDecision decision, String correlationId, Instant now) {
        return switch (decision) {
            case MISSING ->
                revokeAndGrant(
                        parent,
                        now,
                        "rotation_replay_missing",
                        correlationId,
                        "refresh_rotation_conflict",
                        RefreshGrantException.Code.ROTATION_CONFLICT,
                        "Refresh rotation replay is unavailable");
            case MISMATCH ->
                revokeAndGrant(
                        parent,
                        now,
                        "rotation_replay_mismatch",
                        correlationId,
                        "refresh_rotation_conflict",
                        RefreshGrantException.Code.ROTATION_CONFLICT,
                        "Refresh rotation replay does not match persisted state");
            case REQUEST_MISMATCH ->
                revokeAndGrant(
                        parent,
                        now,
                        "token_reuse_detected",
                        correlationId,
                        "refresh_token_reuse_detected",
                        RefreshGrantException.Code.TOKEN_REUSE_DETECTED,
                        "Refresh token reuse detected");
            case EXPIRED ->
                revokeAndGrant(
                        parent,
                        now,
                        "idempotency_replay_expired",
                        correlationId,
                        "refresh_replay_expired",
                        RefreshGrantException.Code.IDEMPOTENCY_REPLAY_EXPIRED,
                        "Refresh rotation replay window expired");
            default -> throw new IllegalStateException("Unexpected refresh replay decision: " + decision);
        };
    }

    /** Reconstitutes the pure family aggregate from a snapshot held under persistence locks. */
    private RefreshTokenFamily toFamily(LockedRefreshToken token) {
        return new RefreshTokenFamily(
                token.familyId(),
                token.deviceId(),
                token.tokenId(),
                token.generation(),
                token.tokenExpiresAt(),
                token.idleExpiresAt(),
                token.absoluteExpiresAt(),
                token.consumedAt(),
                token.tokenRevokedAt(),
                token.familyRevokedAt(),
                token.deviceRevokedAt(),
                token.successorFamilyId(),
                token.trusted(),
                Duration.ofSeconds(token.idleTtlSeconds()),
                Duration.ofSeconds(token.absoluteTtlSeconds()),
                Duration.ofSeconds(token.rolloverWindowSeconds()));
    }

    /** Persists a family/device-scoped revocation before returning the requested stable grant failure. */
    private RefreshGrantException revokeAndGrant(
            LockedRefreshToken parent,
            Instant now,
            String reason,
            String correlationId,
            String eventType,
            RefreshGrantException.Code code,
            String message) {
        store.revokeFamily(
                new FamilyRevocation(parent.familyId(), now, reason, correlationId, eventType));
        publishRevoked(parent.userId(), null);
        return grant(code, message);
    }

    private void publishRevoked(UUID userId, UUID familyId) {
        if (eventPublisher != null && userId != null) {
            eventPublisher.publishEvent(new SessionRevokedEvent(userId, familyId));
        }
    }

    /** Serializes and encrypts the exact issued-token response for idempotent replay. */
    private RefreshReplayCipher.EncryptedReplay encryptReplay(
            UUID requestId, LockedRefreshToken parent, IssuedTokenSet issued) {
        try {
            return replayCipher.encrypt(
                    requestId, parent.tokenId(), parent.familyId(), objectMapper.writeValueAsBytes(issued));
        } catch (JacksonException exception) {
            throw new IllegalStateException("Unable to serialize refresh replay response", exception);
        }
    }

    /** Parses refresh claims while collapsing token failures into the stable invalid-grant error. */
    private Claims parseClaims(String rawToken) {
        try {
            return jwtService.parseRefreshClaims(rawToken);
        } catch (RuntimeException exception) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Refresh grant is invalid");
        }
    }

    /** Verifies that subject, token, family, and generation claims match the locked state. */
    private void validateClaims(Claims claims, LockedRefreshToken token) {
        Integer generation = claims.get("gen", Integer.class);
        if (!token.userId().toString().equals(claims.getSubject())
                || !token.jti().toString().equals(claims.get("jti", String.class))
                || !token.familyId().toString().equals(claims.get("fid", String.class))
                || generation == null
                || generation != token.generation()) {
            throw grant(
                    RefreshGrantException.Code.INVALID_GRANT,
                    "Refresh grant claims do not match persisted state");
        }
    }

    /** Hashes a supplied bearer token while preserving the stable invalid-grant boundary. */
    private String hashSafely(String rawToken) {
        try {
            return hasher.hash(rawToken);
        } catch (IllegalArgumentException exception) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Refresh grant is invalid");
        }
    }

    private static Instant min(Instant left, Instant right) {
        return left.isBefore(right) ? left : right;
    }

    private static RefreshGrantException grant(RefreshGrantException.Code code, String message) {
        return new RefreshGrantException(code, message);
    }

    /** Rejects non-positive configured lifetimes before the service can issue any token family. */
    private static Duration requirePositive(Duration duration, String label) {
        Objects.requireNonNull(duration, label + " is required");
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException(label + " must be positive");
        }
        return duration;
    }

    private static Duration requireNonNegative(Duration duration, String label) {
        Objects.requireNonNull(duration, label + " is required");
        if (duration.isNegative()) {
            throw new IllegalArgumentException(label + " must not be negative");
        }
        return duration;
    }

    /** Token response persisted for exact idempotent replay. */
    public record IssuedTokenSet(
            UUID userId,
            String accessToken,
            String refreshToken,
            String tokenType,
            UUID familyId,
            int generation,
            Instant accessTokenExpiresAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            UUID deviceId,
            boolean trusted,
            boolean rolledOver) {

        /** Convenience constructor for legacy non-trusted, non-rollover unit-test fixtures. */
        public IssuedTokenSet(
                UUID userId,
                String accessToken,
                String refreshToken,
                String tokenType,
                UUID familyId,
                int generation,
                Instant accessTokenExpiresAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt) {
            this(
                    userId,
                    accessToken,
                    refreshToken,
                    tokenType,
                    familyId,
                    generation,
                    accessTokenExpiresAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    familyId,
                    false,
                    false);
        }
    }
}
