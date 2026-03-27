package com.example.kakeibo.contexts.identity.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenStorePort {

    Optional<StoredRefreshToken> findByToken(String token);

    void save(StoredRefreshToken token);

    void delete(String token);

    record StoredRefreshToken(
            UUID id,
            UUID userId,
            String token,
            UUID jti,
            OffsetDateTime expiresAt,
            boolean revoked,
            OffsetDateTime createdAt) {
    }
}
