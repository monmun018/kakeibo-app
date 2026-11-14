package kakeibo.contexts.identity.passwordreset.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** Application persistence contract for password reset token lifecycle operations. */
public interface PasswordResetTokenRepository {

    /** Finds reset-token state by its bearer value. */
    Optional<PasswordResetTokenRecord> findByToken(String token);

    /** Marks prior tokens for the user and all tokens expired before the supplied time as used. */
    void expireOld(UUID userId, OffsetDateTime now);

    /** Persists reset-token state and returns any generated identifier. */
    PasswordResetTokenRecord save(PasswordResetTokenRecord token);

    /** Persistence-neutral reset-token state. */
    record PasswordResetTokenRecord(
            UUID id,
            UUID userId,
            String token,
            OffsetDateTime expiresAt,
            boolean used,
            OffsetDateTime createdAt) {}
}
