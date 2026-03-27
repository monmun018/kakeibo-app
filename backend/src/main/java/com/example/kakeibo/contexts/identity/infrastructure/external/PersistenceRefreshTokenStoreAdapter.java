package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class PersistenceRefreshTokenStoreAdapter implements RefreshTokenStorePort {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;

    public PersistenceRefreshTokenStoreAdapter(
            RefreshTokenRepository refreshTokenRepository,
            UserRepository userRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
    }

    @Override
    public Optional<StoredRefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByToken(token).map(this::toStoredToken);
    }

    @Override
    public void save(StoredRefreshToken token) {
        RefreshTokenEntity entity = token.id() != null
                ? refreshTokenRepository.findById(token.id()).orElseGet(RefreshTokenEntity::new)
                : new RefreshTokenEntity();
        entity.setUser(userRepository.findById(token.userId()).orElseThrow(() -> new NotFoundException("User not found")));
        entity.setToken(token.token());
        entity.setJti(token.jti());
        entity.setExpiresAt(token.expiresAt());
        entity.setRevoked(token.revoked());
        entity.setCreatedAt(token.createdAt());
        refreshTokenRepository.save(entity);
    }

    @Override
    public void delete(String token) {
        refreshTokenRepository.findByToken(token).ifPresent(refreshTokenRepository::delete);
    }

    private StoredRefreshToken toStoredToken(RefreshTokenEntity entity) {
        return new StoredRefreshToken(
                entity.getId(),
                entity.getUser().getId(),
                entity.getToken(),
                entity.getJti(),
                entity.getExpiresAt(),
                entity.isRevoked(),
                entity.getCreatedAt());
    }
}
