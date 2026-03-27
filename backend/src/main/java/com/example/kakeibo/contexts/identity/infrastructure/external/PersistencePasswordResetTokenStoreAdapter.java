package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.identity.application.port.PasswordResetTokenStorePort;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.PasswordResetTokenEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.PasswordResetTokenRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistencePasswordResetTokenStoreAdapter implements PasswordResetTokenStorePort {

    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final UserRepository userRepository;

    public PersistencePasswordResetTokenStoreAdapter(
            PasswordResetTokenRepository passwordResetTokenRepository,
            UserRepository userRepository) {
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.userRepository = userRepository;
    }

    @Override
    public Optional<StoredPasswordResetToken> findByToken(String token) {
        return passwordResetTokenRepository.findByToken(token).map(this::toStoredToken);
    }

    @Override
    public void expireOld(UUID userId, OffsetDateTime now) {
        passwordResetTokenRepository.expireOld(userId, now);
    }

    @Override
    public StoredPasswordResetToken save(StoredPasswordResetToken token) {
        PasswordResetTokenEntity entity = token.id() != null
                ? passwordResetTokenRepository.findById(token.id()).orElseGet(PasswordResetTokenEntity::new)
                : new PasswordResetTokenEntity();
        entity.setUser(userRepository.findById(token.userId()).orElseThrow(() -> new NotFoundException("User not found")));
        entity.setToken(token.token());
        entity.setExpiresAt(token.expiresAt());
        entity.setUsed(token.used());
        entity.setCreatedAt(token.createdAt());
        return toStoredToken(passwordResetTokenRepository.save(entity));
    }

    private StoredPasswordResetToken toStoredToken(PasswordResetTokenEntity entity) {
        return new StoredPasswordResetToken(
                entity.getId(),
                entity.getUser().getId(),
                entity.getToken(),
                entity.getExpiresAt(),
                entity.isUsed(),
                entity.getCreatedAt());
    }
}
