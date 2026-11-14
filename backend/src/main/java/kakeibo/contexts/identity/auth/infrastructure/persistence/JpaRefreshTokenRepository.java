package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.RefreshTokenHasher;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.FamilyRevocation;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.LockedRefreshToken;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.NewTokenFamily;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RefreshTokenRecord;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationCommit;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationReplay;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

/** Persists refresh families, rotations, encrypted replays, and security events atomically. */
@Component
public class JpaRefreshTokenRepository implements RefreshTokenRepository {

    private final RefreshTokenJpaRepository refreshTokenRepository;
    private final RefreshTokenFamilyJpaRepository refreshTokenFamilyRepository;
    private final RefreshRotationRequestJpaRepository refreshRotationRequestRepository;
    private final AuthSecurityEventJpaRepository authSecurityEventRepository;
    private final UserJpaRepository userJpaRepository;
    private final RefreshTokenHasher refreshTokenHasher;

    /** Creates the refresh-token store from the repositories participating in its atomic writes. */
    public JpaRefreshTokenRepository(
            RefreshTokenJpaRepository refreshTokenRepository,
            RefreshTokenFamilyJpaRepository refreshTokenFamilyRepository,
            RefreshRotationRequestJpaRepository refreshRotationRequestRepository,
            AuthSecurityEventJpaRepository authSecurityEventRepository,
            UserJpaRepository userJpaRepository,
            RefreshTokenHasher refreshTokenHasher) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenFamilyRepository = refreshTokenFamilyRepository;
        this.refreshRotationRequestRepository = refreshRotationRequestRepository;
        this.authSecurityEventRepository = authSecurityEventRepository;
        this.userJpaRepository = userJpaRepository;
        this.refreshTokenHasher = refreshTokenHasher;
    }

    @Override
    public Optional<RefreshTokenRecord> findByToken(String token) {
        return refreshTokenRepository
                .findByTokenHash(refreshTokenHasher.hash(token))
                .map(this::toStoredToken);
    }

    /** Persists legacy token state and supplies a generation-zero family when the token has none. */
    @Override
    public void save(RefreshTokenRecord token) {
        RefreshTokenEntity entity =
                token.id() != null
                        ? refreshTokenRepository.findById(token.id()).orElseGet(RefreshTokenEntity::new)
                        : new RefreshTokenEntity();
        var user =
                userJpaRepository
                        .findById(token.userId())
                        .orElseThrow(() -> new NotFoundException("User not found"));
        entity.setUser(user);
        if (entity.getFamily() == null) {
            final long legacyTokenIdleHours = 24L;
            OffsetDateTime idleExpiresAt = token.createdAt().plusHours(legacyTokenIdleHours);
            if (idleExpiresAt.isAfter(token.expiresAt())) {
                idleExpiresAt = token.expiresAt();
            }
            RefreshTokenFamilyEntity family = new RefreshTokenFamilyEntity();
            family.setId(UuidGenerator.nextUuid());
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
        refreshTokenRepository
                .findByTokenHash(refreshTokenHasher.hash(token))
                .ifPresent(refreshTokenRepository::delete);
    }

    /**
     * Locks the token before its family and returns one coherent snapshot for the caller's rotation
     * transaction.
     */
    @Override
    public Optional<LockedRefreshToken> lockByTokenHash(String tokenHash) {
        return refreshTokenRepository
                .findByTokenHashForUpdate(tokenHash)
                .map(
                        token -> {
                            RefreshTokenFamilyEntity family =
                                    refreshTokenFamilyRepository
                                            .findByIdForUpdate(token.getFamily().getId())
                                            .orElseThrow(
                                                    () -> new IllegalStateException("Refresh token family is missing"));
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

    /**
     * Within the caller's transaction, persists the successor, parent consumption, family deadline,
     * and replay row; rejects a parent-family association or absolute deadline that changed after
     * locking.
     */
    @Override
    public void commitRotation(RotationCommit rotation) {
        RefreshTokenEntity parent =
                refreshTokenRepository
                        .findById(rotation.parentTokenId())
                        .orElseThrow(() -> new IllegalStateException("Locked refresh token is missing"));
        RefreshTokenFamilyEntity family =
                refreshTokenFamilyRepository
                        .findById(rotation.familyId())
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
    public Optional<RotationReplay> findReplayByConsumedTokenId(UUID consumedTokenId) {
        return refreshRotationRequestRepository
                .findByConsumedTokenId(consumedTokenId)
                .map(
                        replay ->
                                new RotationReplay(
                                        replay.getRequestId(),
                                        replay.getConsumedToken().getId(),
                                        replay.getFamily().getId(),
                                        replay.getKeyVersion(),
                                        replay.getNonce(),
                                        replay.getCiphertext(),
                                        instant(replay.getExpiresAt())));
    }

    /**
     * Within the caller's transaction, persists family revocation, revokes every still-active family
     * token, and records its security event.
     */
    @Override
    public void revokeFamily(FamilyRevocation revocation) {
        RefreshTokenFamilyEntity family =
                refreshTokenFamilyRepository
                        .findById(revocation.familyId())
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

    /** Persists a generation-zero family and initial token within the caller's transaction. */
    @Override
    public void createFamily(NewTokenFamily newFamily) {
        var user =
                userJpaRepository
                        .findById(newFamily.userId())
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

    /** Maps the legacy token entity to persistence-neutral state. */
    private RefreshTokenRecord toStoredToken(RefreshTokenEntity entity) {
        return new RefreshTokenRecord(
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
