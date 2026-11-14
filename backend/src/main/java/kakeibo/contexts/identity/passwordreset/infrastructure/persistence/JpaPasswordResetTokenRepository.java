package kakeibo.contexts.identity.passwordreset.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetTokenRepository;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetTokenRepository.PasswordResetTokenRecord;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

/** Maps reset-token lifecycle operations to the existing password_reset_tokens table. */
@Component
public class JpaPasswordResetTokenRepository implements PasswordResetTokenRepository {

    private final PasswordResetTokenJpaRepository passwordResetTokenRepository;
    private final UserJpaRepository userJpaRepository;

    /** Creates the reset-token adapter over its token and user persistence dependencies. */
    public JpaPasswordResetTokenRepository(
            PasswordResetTokenJpaRepository passwordResetTokenRepository,
            UserJpaRepository userJpaRepository) {
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.userJpaRepository = userJpaRepository;
    }

    @Override
    public Optional<PasswordResetTokenRecord> findByToken(String token) {
        return passwordResetTokenRepository.findByToken(token).map(this::toStoredToken);
    }

    @Override
    public void expireOld(UUID userId, OffsetDateTime now) {
        passwordResetTokenRepository.expireOld(userId, now);
    }

    @Override
    public PasswordResetTokenRecord save(PasswordResetTokenRecord token) {
        PasswordResetTokenEntity entity =
                token.id() != null
                        ? passwordResetTokenRepository
                                .findById(token.id())
                                .orElseGet(PasswordResetTokenEntity::new)
                        : new PasswordResetTokenEntity();
        entity.setUser(
                userJpaRepository
                        .findById(token.userId())
                        .orElseThrow(() -> new NotFoundException("User not found")));
        entity.setToken(token.token());
        entity.setExpiresAt(token.expiresAt());
        entity.setUsed(token.used());
        entity.setCreatedAt(token.createdAt());
        return toStoredToken(passwordResetTokenRepository.save(entity));
    }

    /** Maps the reset-token entity to persistence-neutral workflow state. */
    private PasswordResetTokenRecord toStoredToken(PasswordResetTokenEntity entity) {
        return new PasswordResetTokenRecord(
                entity.getId(),
                entity.getUser().getId(),
                entity.getToken(),
                entity.getExpiresAt(),
                entity.isUsed(),
                entity.getCreatedAt());
    }
}
