package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.identity.application.RefreshTokenHasher;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenFamilyEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenFamilyRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class PersistenceRefreshTokenStoreAdapter implements RefreshTokenStorePort {

    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    private final UserRepository userRepository;
    private final RefreshTokenHasher refreshTokenHasher;

    public PersistenceRefreshTokenStoreAdapter(
            RefreshTokenRepository refreshTokenRepository,
            RefreshTokenFamilyRepository refreshTokenFamilyRepository,
            UserRepository userRepository,
            RefreshTokenHasher refreshTokenHasher) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenFamilyRepository = refreshTokenFamilyRepository;
        this.userRepository = userRepository;
        this.refreshTokenHasher = refreshTokenHasher;
    }

    @Override
    public Optional<StoredRefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByTokenHash(refreshTokenHasher.hash(token)).map(this::toStoredToken);
    }

    @Override
    public void save(StoredRefreshToken token) {
        RefreshTokenEntity entity = token.id() != null
                ? refreshTokenRepository.findById(token.id()).orElseGet(RefreshTokenEntity::new)
                : new RefreshTokenEntity();
        var user = userRepository.findById(token.userId()).orElseThrow(() -> new NotFoundException("User not found"));
        entity.setUser(user);
        if (entity.getFamily() == null) {
            OffsetDateTime idleExpiresAt = token.createdAt().plusHours(24);
            if (idleExpiresAt.isAfter(token.expiresAt())) {
                idleExpiresAt = token.expiresAt();
            }
            RefreshTokenFamilyEntity family = new RefreshTokenFamilyEntity();
            family.setUser(user);
            family.setCreatedAt(token.createdAt());
            family.setIdleExpiresAt(idleExpiresAt);
            family.setAbsoluteExpiresAt(token.expiresAt());
            family.setLastRotatedAt(token.createdAt());
            entity.setFamily(refreshTokenFamilyRepository.save(family));
            entity.setGeneration(0);
        }
        entity.setTokenHash(refreshTokenHasher.hash(token.token()));
        entity.setJti(token.jti());
        entity.setExpiresAt(token.expiresAt());
        entity.setRevokedAt(token.revoked() ? OffsetDateTime.now() : null);
        entity.setRevocationReason(token.revoked() ? "legacy_adapter_revoke" : null);
        entity.setCreatedAt(token.createdAt());
        refreshTokenRepository.save(entity);
    }

    @Override
    public void delete(String token) {
        refreshTokenRepository.findByTokenHash(refreshTokenHasher.hash(token)).ifPresent(refreshTokenRepository::delete);
    }

    private StoredRefreshToken toStoredToken(RefreshTokenEntity entity) {
        return new StoredRefreshToken(
                entity.getId(),
                entity.getUser().getId(),
                entity.getTokenHash(),
                entity.getJti(),
                entity.getExpiresAt(),
                entity.getRevokedAt() != null,
                entity.getCreatedAt());
    }
}
