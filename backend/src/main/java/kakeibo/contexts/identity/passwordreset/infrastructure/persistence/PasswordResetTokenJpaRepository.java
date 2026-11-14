package kakeibo.contexts.identity.passwordreset.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for reset tokens and bulk expiry. */
public interface PasswordResetTokenJpaRepository
        extends JpaRepository<PasswordResetTokenEntity, UUID> {

    /** Finds reset-token state by the bearer value supplied by the caller. */
    Optional<PasswordResetTokenEntity> findByToken(String token);

    /** Marks prior user tokens and all globally expired tokens as unusable. */
    @Modifying
    @Query(
            "update PasswordResetTokenEntity t set t.used = true where t.user.id = :userId or t.expiresAt < :now")
    int expireOld(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);
}
