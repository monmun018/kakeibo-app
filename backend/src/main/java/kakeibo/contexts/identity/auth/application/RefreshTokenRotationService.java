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
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationCommit;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationReplay;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.Replay;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.ReplayDecision;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.RotationDecision;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.RotationTransition;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.security.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Coordinates refresh-token locking, cryptography, persistence, metrics events, and transactions.
 */
@Service
public class RefreshTokenRotationService {

    private final RefreshTokenRepository store;
    private final RefreshTokenHasher hasher;
    private final RefreshReplayCipher replayCipher;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Duration idleLifetime;
    private final Duration absoluteLifetime;
    private final Duration replayTtl;

    /** Creates the production rotation service from configured token lifetimes. */
    @Autowired
    public RefreshTokenRotationService(
            RefreshTokenRepository store,
            RefreshTokenHasher hasher,
            RefreshReplayCipher replayCipher,
            JwtService jwtService,
            ObjectMapper objectMapper,
            @Value("${app.security.refresh-token.idle-expiration-seconds}") long idleLifetimeSeconds,
            @Value("${app.security.refresh-token.absolute-expiration-seconds}")
                    long absoluteLifetimeSeconds,
            @Value("${app.security.refresh-token.replay-ttl-seconds}") long replayTtlSeconds) {
        this(
                store,
                hasher,
                replayCipher,
                jwtService,
                objectMapper,
                Clock.systemUTC(),
                Duration.ofSeconds(idleLifetimeSeconds),
                Duration.ofSeconds(absoluteLifetimeSeconds),
                Duration.ofSeconds(replayTtlSeconds));
    }

    /**
     * Creates a rotation service with explicit time and lifetime boundaries for deterministic tests.
     */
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
        this.store = store;
        this.hasher = hasher;
        this.replayCipher = replayCipher;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.idleLifetime = requirePositive(idleLifetime, "Idle lifetime");
        this.absoluteLifetime = requirePositive(absoluteLifetime, "Absolute lifetime");
        this.replayTtl = requirePositive(replayTtl, "Replay TTL");
    }

    /** Rotates a locked token or returns its exact eligible idempotent replay. */
    @Transactional(noRollbackFor = RefreshGrantException.class)
    public IssuedTokenSet rotate(String rawToken, UUID rotationRequestId, String correlationId) {
        if (rotationRequestId == null) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Rotation request ID is required");
        }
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

        RotationTransition transition = family.nextRotation(now, idleLifetime);
        Instant nextIdleExpiry = transition.nextIdleExpiresAt();
        UUID successorJti = UuidGenerator.nextUuid();
        int successorGeneration = transition.successorGeneration();
        String accessToken =
                jwtService.generateAccessToken(parent.userId(), parent.email(), parent.role());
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
                        parent.absoluteExpiresAt());

        RefreshReplayCipher.EncryptedReplay encrypted =
                encryptReplay(rotationRequestId, parent, issued);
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
                        now.plus(replayTtl)));
        return issued;
    }

    /** Creates generation zero and persists its idle and absolute lifetime boundaries. */
    @Transactional
    public IssuedTokenSet createFamily(IdentityUser user) {
        Objects.requireNonNull(user, "Identity user is required");
        Instant now = clock.instant();
        UUID familyId = UuidGenerator.nextUuid();
        RefreshTokenFamily family =
                RefreshTokenFamily.start(familyId, now, idleLifetime, absoluteLifetime);
        UUID jti = UuidGenerator.nextUuid();
        String accessToken = jwtService.generateAccessToken(user.id(), user.email(), user.role());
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
                        user.id(),
                        hasher.hash(refreshToken),
                        jti,
                        family.generation(),
                        now,
                        family.idleExpiresAt(),
                        family.absoluteExpiresAt()));
        return new IssuedTokenSet(
                user.id(),
                accessToken,
                refreshToken,
                "Bearer",
                family.id(),
                family.generation(),
                jwtService.parseAccessClaims(accessToken).getExpiration().toInstant(),
                family.idleExpiresAt(),
                family.absoluteExpiresAt());
    }

    /** Revokes the family identified by a non-empty raw token when it is still active. */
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
                            }
                        });
    }

    /**
     * Returns an eligible exact replay or revokes the family with the matching stable grant error.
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

    /** Maps a terminal rotation decision to its family revocation and stable grant failure. */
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

    /** Maps an ineligible replay decision to its family revocation and stable grant failure. */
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
                token.tokenId(),
                token.generation(),
                token.tokenExpiresAt(),
                token.idleExpiresAt(),
                token.absoluteExpiresAt(),
                token.consumedAt(),
                token.tokenRevokedAt(),
                token.familyRevokedAt());
    }

    /** Persists a family-scoped revocation before returning the requested stable grant failure. */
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
        return grant(code, message);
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
            Instant absoluteExpiresAt) {}
}
