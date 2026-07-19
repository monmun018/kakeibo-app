package com.example.kakeibo.contexts.identity.application;

import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.LockedRefreshToken;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.FamilyRevocation;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.NewTokenFamily;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.RotationCommit;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.StoredRotationReplay;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import com.example.kakeibo.platform.security.JwtService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenRotationService {

    private final RefreshTokenStorePort store;
    private final RefreshTokenHasher hasher;
    private final RefreshReplayCipher replayCipher;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Duration idleLifetime;
    private final Duration absoluteLifetime;
    private final Duration replayTtl;

    @Autowired
    public RefreshTokenRotationService(
            RefreshTokenStorePort store,
            RefreshTokenHasher hasher,
            RefreshReplayCipher replayCipher,
            JwtService jwtService,
            ObjectMapper objectMapper,
            @Value("${app.security.refresh-token.idle-expiration-seconds}") long idleLifetimeSeconds,
            @Value("${app.security.refresh-token.absolute-expiration-seconds}") long absoluteLifetimeSeconds,
            @Value("${app.security.refresh-token.replay-ttl-seconds}") long replayTtlSeconds) {
        this(store, hasher, replayCipher, jwtService, objectMapper, Clock.systemUTC(),
                Duration.ofSeconds(idleLifetimeSeconds),
                Duration.ofSeconds(absoluteLifetimeSeconds),
                Duration.ofSeconds(replayTtlSeconds));
    }

    RefreshTokenRotationService(
            RefreshTokenStorePort store,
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

    @Transactional(noRollbackFor = RefreshGrantException.class)
    public IssuedTokenSet rotate(String rawToken, UUID rotationRequestId, String correlationId) {
        if (rotationRequestId == null) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Rotation request ID is required");
        }
        LockedRefreshToken parent = store.lockByTokenHash(hashSafely(rawToken))
                .orElseThrow(() -> grant(RefreshGrantException.Code.INVALID_GRANT, "Refresh grant is invalid"));
        validateClaims(parseClaims(rawToken), parent);

        Instant now = clock.instant();
        if (parent.familyRevokedAt() != null) {
            throw grant(RefreshGrantException.Code.FAMILY_REVOKED, "Refresh token family is revoked");
        }
        if (parent.consumedAt() != null) {
            return replayOrRevoke(parent, rotationRequestId, correlationId, now);
        }
        if (parent.tokenRevokedAt() != null) {
            throw revokeAndGrant(
                    parent,
                    now,
                    "token_revoked",
                    correlationId,
                    "refresh_token_reuse_detected",
                    RefreshGrantException.Code.TOKEN_REUSE_DETECTED,
                    "Refresh token reuse detected");
        }
        if (!now.isBefore(parent.absoluteExpiresAt())) {
            throw revokeAndGrant(
                    parent, now, "absolute_expired", correlationId, "refresh_family_absolute_expired",
                    RefreshGrantException.Code.SESSION_ABSOLUTE_EXPIRED,
                    "Refresh session absolute lifetime expired");
        }
        if (!now.isBefore(parent.idleExpiresAt()) || !now.isBefore(parent.tokenExpiresAt())) {
            throw revokeAndGrant(
                    parent, now, "idle_expired", correlationId, "refresh_family_idle_expired",
                    RefreshGrantException.Code.SESSION_IDLE_EXPIRED,
                    "Refresh session idle lifetime expired");
        }

        Instant nextIdleExpiry = min(now.plus(idleLifetime), parent.absoluteExpiresAt());
        UUID successorJti = UUID.randomUUID();
        int successorGeneration = parent.generation() + 1;
        String accessToken = jwtService.generateAccessToken(parent.userId(), parent.email(), parent.role());
        String refreshToken = jwtService.generateRefreshToken(
                parent.userId(), parent.email(), parent.role(), successorJti,
                parent.familyId(), successorGeneration, nextIdleExpiry);
        Instant accessExpiresAt = jwtService.parseAccessClaims(accessToken).getExpiration().toInstant();
        IssuedTokenSet issued = new IssuedTokenSet(
                parent.userId(), accessToken, refreshToken, "Bearer", parent.familyId(),
                successorGeneration, accessExpiresAt, nextIdleExpiry, parent.absoluteExpiresAt());

        RefreshReplayCipher.EncryptedReplay encrypted = encryptReplay(rotationRequestId, parent, issued);
        store.commitRotation(new RotationCommit(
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

    @Transactional
    public IssuedTokenSet createFamily(IdentityUser user) {
        Objects.requireNonNull(user, "Identity user is required");
        Instant now = clock.instant();
        Instant absoluteExpiresAt = now.plus(absoluteLifetime);
        Instant idleExpiresAt = min(now.plus(idleLifetime), absoluteExpiresAt);
        UUID familyId = UUID.randomUUID();
        UUID jti = UUID.randomUUID();
        String accessToken = jwtService.generateAccessToken(user.id(), user.email(), user.role());
        String refreshToken = jwtService.generateRefreshToken(
                user.id(), user.email(), user.role(), jti, familyId, 0, idleExpiresAt);
        store.createFamily(new NewTokenFamily(
                familyId,
                user.id(),
                hasher.hash(refreshToken),
                jti,
                0,
                now,
                idleExpiresAt,
                absoluteExpiresAt));
        return new IssuedTokenSet(
                user.id(),
                accessToken,
                refreshToken,
                "Bearer",
                familyId,
                0,
                jwtService.parseAccessClaims(accessToken).getExpiration().toInstant(),
                idleExpiresAt,
                absoluteExpiresAt);
    }

    @Transactional(noRollbackFor = RefreshGrantException.class)
    public void revokeFamily(String rawToken, String reason, String correlationId) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        store.lockByTokenHash(hashSafely(rawToken)).ifPresent(token -> {
            if (token.familyRevokedAt() == null) {
                store.revokeFamily(new FamilyRevocation(
                        token.familyId(),
                        clock.instant(),
                        reason,
                        correlationId,
                        "refresh_family_revoked"));
            }
        });
    }

    private IssuedTokenSet replayOrRevoke(
            LockedRefreshToken parent,
            UUID rotationRequestId,
            String correlationId,
            Instant now) {
        StoredRotationReplay replay = store.findReplayByConsumedTokenId(parent.tokenId())
                .orElseThrow(() -> revokeAndGrant(
                        parent, now, "rotation_replay_missing", correlationId, "refresh_rotation_conflict",
                        RefreshGrantException.Code.ROTATION_CONFLICT,
                        "Refresh rotation replay is unavailable"));
        if (!replay.familyId().equals(parent.familyId())
                || !replay.consumedTokenId().equals(parent.tokenId())) {
            throw revokeAndGrant(
                    parent, now, "rotation_replay_mismatch", correlationId, "refresh_rotation_conflict",
                    RefreshGrantException.Code.ROTATION_CONFLICT,
                    "Refresh rotation replay does not match persisted state");
        }
        if (!replay.requestId().equals(rotationRequestId)) {
            throw revokeAndGrant(
                    parent, now, "token_reuse_detected", correlationId, "refresh_token_reuse_detected",
                    RefreshGrantException.Code.TOKEN_REUSE_DETECTED,
                    "Refresh token reuse detected");
        }
        if (!now.isBefore(replay.expiresAt())) {
            throw revokeAndGrant(
                    parent, now, "idempotency_replay_expired", correlationId, "refresh_replay_expired",
                    RefreshGrantException.Code.IDEMPOTENCY_REPLAY_EXPIRED,
                    "Refresh rotation replay window expired");
        }
        try {
            byte[] plaintext = replayCipher.decrypt(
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
                    parent, now, "rotation_replay_unreadable", correlationId, "refresh_rotation_conflict",
                    RefreshGrantException.Code.ROTATION_CONFLICT,
                    "Refresh rotation replay is unreadable");
        }
    }

    private RefreshGrantException revokeAndGrant(
            LockedRefreshToken parent,
            Instant now,
            String reason,
            String correlationId,
            String eventType,
            RefreshGrantException.Code code,
            String message) {
        store.revokeFamily(new FamilyRevocation(
                parent.familyId(), now, reason, correlationId, eventType));
        return grant(code, message);
    }

    private RefreshReplayCipher.EncryptedReplay encryptReplay(
            UUID requestId, LockedRefreshToken parent, IssuedTokenSet issued) {
        try {
            return replayCipher.encrypt(
                    requestId, parent.tokenId(), parent.familyId(), objectMapper.writeValueAsBytes(issued));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize refresh replay response", exception);
        }
    }

    private Claims parseClaims(String rawToken) {
        try {
            return jwtService.parseRefreshClaims(rawToken);
        } catch (RuntimeException exception) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Refresh grant is invalid");
        }
    }

    private void validateClaims(Claims claims, LockedRefreshToken token) {
        Integer generation = claims.get("gen", Integer.class);
        if (!token.userId().toString().equals(claims.getSubject())
                || !token.jti().toString().equals(claims.get("jti", String.class))
                || !token.familyId().toString().equals(claims.get("fid", String.class))
                || generation == null
                || generation != token.generation()) {
            throw grant(RefreshGrantException.Code.INVALID_GRANT, "Refresh grant claims do not match persisted state");
        }
    }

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

    private static Instant min(Instant left, Instant right) {
        return left.isBefore(right) ? left : right;
    }

    private static Duration requirePositive(Duration duration, String label) {
        Objects.requireNonNull(duration, label + " is required");
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException(label + " must be positive");
        }
        return duration;
    }

    public record IssuedTokenSet(
            UUID userId,
            String accessToken,
            String refreshToken,
            String tokenType,
            UUID familyId,
            int generation,
            Instant accessTokenExpiresAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {
    }
}
