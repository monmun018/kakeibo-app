package com.example.kakeibo.contexts.identity.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenStorePort {

    Optional<StoredRefreshToken> findByToken(String token);

    void save(StoredRefreshToken token);

    void delete(String token);

    Optional<LockedRefreshToken> lockByTokenHash(String tokenHash);

    void commitRotation(RotationCommit rotation);

    Optional<StoredRotationReplay> findReplayByConsumedTokenId(UUID consumedTokenId);

    void revokeFamily(FamilyRevocation revocation);

    void createFamily(NewTokenFamily family);

    record StoredRefreshToken(
            UUID id,
            UUID userId,
            String token,
            UUID jti,
            OffsetDateTime expiresAt,
            boolean revoked,
            OffsetDateTime createdAt) {
    }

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
            java.time.Instant familyRevokedAt) {
    }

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
            java.time.Instant replayExpiresAt) {
    }

    record StoredRotationReplay(
            UUID requestId,
            UUID consumedTokenId,
            UUID familyId,
            String keyVersion,
            byte[] nonce,
            byte[] ciphertext,
            java.time.Instant expiresAt) {
    }

    record FamilyRevocation(
            UUID familyId,
            java.time.Instant revokedAt,
            String reason,
            String correlationId,
            String eventType) {
    }

    record NewTokenFamily(
            UUID familyId,
            UUID userId,
            String tokenHash,
            UUID jti,
            int generation,
            java.time.Instant createdAt,
            java.time.Instant idleExpiresAt,
            java.time.Instant absoluteExpiresAt) {
    }
}
