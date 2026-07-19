package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.identity.application.RefreshTokenHasher;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.LockedRefreshToken;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.FamilyRevocation;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.NewTokenFamily;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.RotationCommit;
import com.example.kakeibo.contexts.identity.application.port.RefreshTokenStorePort.StoredRotationReplay;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.AuthSecurityEventEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.AuthSecurityEventRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshRotationRequestEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshRotationRequestRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenFamilyEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenFamilyRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshTokenRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceRefreshTokenStoreAdapter implements RefreshTokenStorePort {

    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    private final RefreshRotationRequestRepository refreshRotationRequestRepository;
    private final AuthSecurityEventRepository authSecurityEventRepository;
    private final UserRepository userRepository;
    private final RefreshTokenHasher refreshTokenHasher;

    public PersistenceRefreshTokenStoreAdapter(
            RefreshTokenRepository refreshTokenRepository,
            RefreshTokenFamilyRepository refreshTokenFamilyRepository,
            RefreshRotationRequestRepository refreshRotationRequestRepository,
            AuthSecurityEventRepository authSecurityEventRepository,
            UserRepository userRepository,
            RefreshTokenHasher refreshTokenHasher) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenFamilyRepository = refreshTokenFamilyRepository;
        this.refreshRotationRequestRepository = refreshRotationRequestRepository;
        this.authSecurityEventRepository = authSecurityEventRepository;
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
            family.setId(UUID.randomUUID());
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

    @Override
    public Optional<LockedRefreshToken> lockByTokenHash(String tokenHash) {
        return refreshTokenRepository.findByTokenHashForUpdate(tokenHash).map(token -> {
            RefreshTokenFamilyEntity family = refreshTokenFamilyRepository
                    .findByIdForUpdate(token.getFamily().getId())
                    .orElseThrow(() -> new IllegalStateException("Refresh token family is missing"));
            return new LockedRefreshToken(
                    token.getId(),
                    family.getId(),
                    family.getUser().getId(),
                    family.getUser().getEmail(),
                    family.getUser().getRole(),
                    token.getJti(),
                    token.getGeneration(),
                    instant(token.getExpiresAt()),
                    instant(family.getIdleExpiresAt()),
                    instant(family.getAbsoluteExpiresAt()),
                    instant(token.getConsumedAt()),
                    instant(token.getRevokedAt()),
                    instant(family.getRevokedAt()));
        });
    }

    @Override
    public void commitRotation(RotationCommit rotation) {
        RefreshTokenEntity parent = refreshTokenRepository.findById(rotation.parentTokenId())
                .orElseThrow(() -> new IllegalStateException("Locked refresh token is missing"));
        RefreshTokenFamilyEntity family = refreshTokenFamilyRepository.findById(rotation.familyId())
                .orElseThrow(() -> new IllegalStateException("Locked refresh token family is missing"));
        if (!family.getId().equals(parent.getFamily().getId())
                || !instant(family.getAbsoluteExpiresAt()).equals(rotation.familyAbsoluteExpiresAt())) {
            throw new IllegalStateException("Refresh rotation state changed unexpectedly");
        }

        RefreshTokenEntity successor = new RefreshTokenEntity();
        successor.setUser(parent.getUser());
        successor.setFamily(family);
        successor.setTokenHash(rotation.successorTokenHash());
        successor.setJti(rotation.successorJti());
        successor.setGeneration(rotation.successorGeneration());
        successor.setParentToken(parent);
        successor.setExpiresAt(at(rotation.successorExpiresAt()));
        successor.setCreatedAt(at(rotation.parentConsumedAt()));
        refreshTokenRepository.save(successor);

        parent.setConsumedAt(at(rotation.parentConsumedAt()));
        refreshTokenRepository.save(parent);
        family.setIdleExpiresAt(at(rotation.familyIdleExpiresAt()));
        family.setLastRotatedAt(at(rotation.parentConsumedAt()));
        refreshTokenFamilyRepository.save(family);

        RefreshRotationRequestEntity replay = new RefreshRotationRequestEntity();
        replay.setRequestId(rotation.requestId());
        replay.setConsumedToken(parent);
        replay.setFamily(family);
        replay.setKeyVersion(rotation.replayKeyVersion());
        replay.setNonce(rotation.replayNonce());
        replay.setCiphertext(rotation.replayCiphertext());
        replay.setCreatedAt(at(rotation.parentConsumedAt()));
        replay.setExpiresAt(at(rotation.replayExpiresAt()));
        refreshRotationRequestRepository.save(replay);
    }

    @Override
    public Optional<StoredRotationReplay> findReplayByConsumedTokenId(UUID consumedTokenId) {
        return refreshRotationRequestRepository.findByConsumedTokenId(consumedTokenId)
                .map(replay -> new StoredRotationReplay(
                        replay.getRequestId(),
                        replay.getConsumedToken().getId(),
                        replay.getFamily().getId(),
                        replay.getKeyVersion(),
                        replay.getNonce(),
                        replay.getCiphertext(),
                        instant(replay.getExpiresAt())));
    }

    @Override
    public void revokeFamily(FamilyRevocation revocation) {
        RefreshTokenFamilyEntity family = refreshTokenFamilyRepository.findById(revocation.familyId())
                .orElseThrow(() -> new IllegalStateException("Locked refresh token family is missing"));
        family.setRevokedAt(at(revocation.revokedAt()));
        family.setRevocationReason(revocation.reason());
        refreshTokenFamilyRepository.save(family);
        refreshTokenRepository.revokeActiveByFamily(
                revocation.familyId(), at(revocation.revokedAt()), revocation.reason());

        AuthSecurityEventEntity event = new AuthSecurityEventEntity();
        event.setFamily(family);
        event.setUser(family.getUser());
        event.setEventType(revocation.eventType());
        event.setReason(revocation.reason());
        event.setCorrelationId(revocation.correlationId());
        event.setMetadata("{}");
        event.setOccurredAt(at(revocation.revokedAt()));
        authSecurityEventRepository.save(event);
    }

    @Override
    public void createFamily(NewTokenFamily newFamily) {
        var user = userRepository.findById(newFamily.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        RefreshTokenFamilyEntity family = new RefreshTokenFamilyEntity();
        family.setId(newFamily.familyId());
        family.setUser(user);
        family.setCreatedAt(at(newFamily.createdAt()));
        family.setIdleExpiresAt(at(newFamily.idleExpiresAt()));
        family.setAbsoluteExpiresAt(at(newFamily.absoluteExpiresAt()));
        family.setLastRotatedAt(at(newFamily.createdAt()));
        family = refreshTokenFamilyRepository.save(family);

        RefreshTokenEntity token = new RefreshTokenEntity();
        token.setUser(user);
        token.setFamily(family);
        token.setTokenHash(newFamily.tokenHash());
        token.setJti(newFamily.jti());
        token.setGeneration(newFamily.generation());
        token.setExpiresAt(at(newFamily.idleExpiresAt()));
        token.setCreatedAt(at(newFamily.createdAt()));
        refreshTokenRepository.save(token);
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

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime at(Instant value) {
        return OffsetDateTime.ofInstant(value, ZoneOffset.UTC);
    }
}
