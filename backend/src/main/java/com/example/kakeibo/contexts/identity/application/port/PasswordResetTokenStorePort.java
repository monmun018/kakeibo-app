package com.example.kakeibo.contexts.identity.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface PasswordResetTokenStorePort {

    Optional<StoredPasswordResetToken> findByToken(String token);

    void expireOld(UUID userId, OffsetDateTime now);

    StoredPasswordResetToken save(StoredPasswordResetToken token);

    record StoredPasswordResetToken(
            UUID id,
            UUID userId,
            String token,
            OffsetDateTime expiresAt,
            boolean used,
            OffsetDateTime createdAt) {
    }
}
