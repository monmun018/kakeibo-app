package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.RefreshTokenHasher;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

/** Persists auth devices, refresh families, rotations, rollovers, encrypted replays, and security events. */
@Component
public class JpaRefreshTokenRepository implements RefreshTokenRepository {

    private final RefreshTokenJpaRepository refreshTokenRepository;
    private final RefreshTokenFamilyJpaRepository refreshTokenFamilyRepository;
    private final AuthDeviceJpaRepository authDeviceRepository;
    private final RefreshRotationRequestJpaRepository refreshRotationRequestRepository;
    private final AuthSecurityEventJpaRepository authSecurityEventRepository;
    private final UserJpaRepository userJpaRepository;
    private final RefreshTokenHasher refreshTokenHasher;

    /** Creates the refresh-token store from the repositories participating in its atomic writes. */
    public JpaRefreshTokenRepository(
            RefreshTokenJpaRepository refreshTokenRepository,
            RefreshTokenFamilyJpaRepository refreshTokenFamilyRepository,
            AuthDeviceJpaRepository authDeviceRepository,
            RefreshRotationRequestJpaRepository refreshRotationRequestRepository,
            AuthSecurityEventJpaRepository authSecurityEventRepository,
            UserJpaRepository userJpaRepository,
            RefreshTokenHasher refreshTokenHasher) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenFamilyRepository = refreshTokenFamilyRepository;
        this.authDeviceRepository = authDeviceRepository;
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

    /** Persists legacy token state and supplies a generation-zero device/family when absent. */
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
            UUID familyId = UuidGenerator.nextUuid();
            AuthDeviceEntity device = new AuthDeviceEntity();
            device.setId(familyId);
            device.setUser(user);
            device.setTrusted(false);
            device.setBrowserLabel("Legacy session");
            device.setCreatedAt(token.createdAt());
            device.setLastActiveAt(token.createdAt());
            device = authDeviceRepository.save(device);

            RefreshTokenFamilyEntity family = new RefreshTokenFamilyEntity();
            family.setId(familyId);
            family.setUser(user);
            family.setDevice(device);
            family.setTrusted(false);
            family.setBrowserLabel("Legacy session");
            family.setCreatedAt(token.createdAt());
            family.setIdleExpiresAt(idleExpiresAt);
            family.setAbsoluteExpiresAt(token.expiresAt());
            family.setLastRotatedAt(token.createdAt());
            family.setLastActiveAt(token.createdAt());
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
     * Acquires locks in strict DAG order ({@code auth_devices -> refresh_tokens -> refresh_token_families})
     * so concurrent rotations, rollovers, and device revocations serialize without deadlocks.
     */
    @Override
    public Optional<LockedRefreshToken> lockByTokenHash(String tokenHash) {
        Optional<UUID> maybeDeviceId = refreshTokenRepository.findDeviceIdByTokenHash(tokenHash);
        if (maybeDeviceId.isEmpty()) {
            return Optional.empty();
        }
        authDeviceRepository.findByIdForUpdate(maybeDeviceId.get());
        return refreshTokenRepository
                .findByTokenHashForUpdate(tokenHash)
                .map(
                        token -> {
                            RefreshTokenFamilyEntity family =
                                    refreshTokenFamilyRepository
                                            .findByIdForUpdate(token.getFamily().getId())
                                            .orElseThrow(
                                                    () -> new IllegalStateException("Refresh token family is missing"));
                            AuthDeviceEntity device = family.getDevice();
                            return new LockedRefreshToken(
                                    token.getId(),
                                    family.getId(),
                                    device.getId(),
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
                                    instant(family.getRevokedAt()),
                                    instant(device.getRevokedAt()),
                                    family.getSuccessorFamilyId(),
                                    family.isTrusted(),
                                    family.getIdleTtlSeconds(),
                                    family.getAbsoluteTtlSeconds(),
                                    family.getRolloverWindowSeconds(),
                                    family.getBrowserLabel());
                        });
    }

    /**
     * Within the caller's transaction, persists the successor, parent consumption, family deadline,
     * optional foreground activity timestamp, and replay row.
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

        OffsetDateTime nowAt = at(rotation.parentConsumedAt());

        RefreshTokenEntity successor = new RefreshTokenEntity();
        successor.setUser(parent.getUser());
        successor.setFamily(family);
        successor.setTokenHash(rotation.successorTokenHash());
        successor.setJti(rotation.successorJti());
        successor.setGeneration(rotation.successorGeneration());
        successor.setParentToken(parent);
        successor.setExpiresAt(at(rotation.successorExpiresAt()));
        successor.setCreatedAt(nowAt);
        refreshTokenRepository.save(successor);

        parent.setConsumedAt(nowAt);
        refreshTokenRepository.save(parent);

        family.setIdleExpiresAt(at(rotation.familyIdleExpiresAt()));
        family.setLastRotatedAt(nowAt);
        if (rotation.updateLastActive()) {
            family.setLastActiveAt(nowAt);
            AuthDeviceEntity device = family.getDevice();
            device.setLastActiveAt(nowAt);
            authDeviceRepository.save(device);
        }
        refreshTokenFamilyRepository.save(family);

        saveReplay(
                rotation.requestId(),
                parent,
                family,
                rotation.replayKeyVersion(),
                rotation.replayNonce(),
                rotation.replayCiphertext(),
                nowAt,
                at(rotation.replayExpiresAt()));

        recordEvent(
                family.getUser(),
                family,
                "refresh_rotated",
                rotation.updateLastActive() ? "foreground" : "background",
                rotation.correlationId(),
                "{\"generation\":" + rotation.successorGeneration() + "}");
    }

    /**
     * Within the caller's transaction, creates a new successor family on the same device, retires
     * the old family, consumes the parent token, issues the new generation-0 token, and stores replay.
     */
    @Override
    public void commitRollover(RolloverCommit rollover) {
        RefreshTokenEntity parent =
                refreshTokenRepository
                        .findById(rollover.parentTokenId())
                        .orElseThrow(() -> new IllegalStateException("Locked refresh token is missing"));
        RefreshTokenFamilyEntity oldFamily =
                refreshTokenFamilyRepository
                        .findById(rollover.oldFamilyId())
                        .orElseThrow(() -> new IllegalStateException("Locked refresh token family is missing"));
        AuthDeviceEntity device =
                authDeviceRepository
                        .findById(rollover.deviceId())
                        .orElseThrow(() -> new IllegalStateException("Locked auth device is missing"));
        if (device.getRevokedAt() != null || oldFamily.getRevokedAt() != null) {
            throw new IllegalStateException("Cannot roll over an already-revoked family or device");
        }

        OffsetDateTime nowAt = at(rollover.parentConsumedAt());

        RefreshTokenFamilyEntity newFamily = new RefreshTokenFamilyEntity();
        newFamily.setId(rollover.newFamilyId());
        newFamily.setUser(oldFamily.getUser());
        newFamily.setDevice(device);
        newFamily.setTrusted(rollover.trusted());
        newFamily.setIdleTtlSeconds(rollover.idleTtlSeconds());
        newFamily.setAbsoluteTtlSeconds(rollover.absoluteTtlSeconds());
        newFamily.setRolloverWindowSeconds(rollover.rolloverWindowSeconds());
        newFamily.setBrowserLabel(rollover.browserLabel());
        newFamily.setCreatedAt(nowAt);
        newFamily.setIdleExpiresAt(at(rollover.newIdleExpiresAt()));
        newFamily.setAbsoluteExpiresAt(at(rollover.newAbsoluteExpiresAt()));
        newFamily.setLastRotatedAt(nowAt);
        newFamily.setLastActiveAt(nowAt);
        newFamily = refreshTokenFamilyRepository.save(newFamily);

        oldFamily.setRevokedAt(nowAt);
        oldFamily.setRevocationReason("family_rolled_over");
        oldFamily.setSuccessorFamilyId(newFamily.getId());
        refreshTokenFamilyRepository.save(oldFamily);

        parent.setConsumedAt(nowAt);
        refreshTokenRepository.save(parent);

        RefreshTokenEntity successor = new RefreshTokenEntity();
        successor.setUser(oldFamily.getUser());
        successor.setFamily(newFamily);
        successor.setTokenHash(rollover.successorTokenHash());
        successor.setJti(rollover.successorJti());
        successor.setGeneration(0);
        successor.setExpiresAt(at(rollover.newIdleExpiresAt()));
        successor.setCreatedAt(nowAt);
        refreshTokenRepository.save(successor);

        device.setLastActiveAt(nowAt);
        authDeviceRepository.save(device);

        saveReplay(
                rollover.requestId(),
                parent,
                oldFamily,
                rollover.replayKeyVersion(),
                rollover.replayNonce(),
                rollover.replayCiphertext(),
                nowAt,
                at(rollover.replayExpiresAt()));

        recordEvent(
                oldFamily.getUser(),
                newFamily,
                "refresh_family_rolled_over",
                "rollover_window",
                rollover.correlationId(),
                "{\"previousFamilyId\":\"" + oldFamily.getId() + "\",\"deviceId\":\"" + device.getId() + "\"}");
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

    @Override
    public boolean isSuccessorFamilyAndInitialTokenActive(UUID successorFamilyId, Instant now) {
        RefreshTokenFamilyEntity successor =
                refreshTokenFamilyRepository.findById(successorFamilyId).orElse(null);
        if (successor == null) {
            return false;
        }
        OffsetDateTime nowAt = at(now);
        if (!refreshTokenFamilyRepository.isFamilyActive(
                successor.getUser().getId(), successorFamilyId, nowAt)) {
            return false;
        }
        return refreshTokenRepository.hasNonRevokedGenerationZero(successorFamilyId, nowAt);
    }

    /**
     * Revokes the owning device and every active family/token attached to it so reuse or expiry on
     * any historical generation also invalidates any rolled-over successor family.
     */
    @Override
    public void revokeFamily(FamilyRevocation revocation) {
        RefreshTokenFamilyEntity family =
                refreshTokenFamilyRepository
                        .findById(revocation.familyId())
                        .orElseThrow(() -> new IllegalStateException("Locked refresh token family is missing"));
        OffsetDateTime revokedAt = at(revocation.revokedAt());
        AuthDeviceEntity device =
                authDeviceRepository
                        .findByIdForUpdate(family.getDevice().getId())
                        .orElse(family.getDevice());
        if (device.getRevokedAt() == null) {
            device.setRevokedAt(revokedAt);
            device.setRevocationReason(revocation.reason());
            authDeviceRepository.save(device);
        }
        refreshTokenFamilyRepository.revokeActiveByDeviceId(
                device.getId(), revokedAt, revocation.reason());
        refreshTokenRepository.revokeActiveByDeviceId(device.getId(), revokedAt, revocation.reason());

        recordEvent(
                family.getUser(),
                family,
                revocation.eventType(),
                revocation.reason(),
                revocation.correlationId(),
                "{\"deviceId\":\"" + device.getId() + "\"}");
    }

    /** Persists a generation-zero device, family, and initial token within the caller's transaction. */
    @Override
    public void createFamily(NewTokenFamily newFamily) {
        var user =
                userJpaRepository
                        .findById(newFamily.userId())
                        .orElseThrow(() -> new NotFoundException("User not found"));
        OffsetDateTime createdAt = at(newFamily.createdAt());

        AuthDeviceEntity device = new AuthDeviceEntity();
        device.setId(newFamily.deviceId());
        device.setUser(user);
        device.setTrusted(newFamily.trusted());
        device.setBrowserLabel(newFamily.browserLabel());
        device.setCreatedAt(createdAt);
        device.setLastActiveAt(createdAt);
        device = authDeviceRepository.save(device);

        RefreshTokenFamilyEntity family = new RefreshTokenFamilyEntity();
        family.setId(newFamily.familyId());
        family.setUser(user);
        family.setDevice(device);
        family.setTrusted(newFamily.trusted());
        family.setIdleTtlSeconds(newFamily.idleTtlSeconds());
        family.setAbsoluteTtlSeconds(newFamily.absoluteTtlSeconds());
        family.setRolloverWindowSeconds(newFamily.rolloverWindowSeconds());
        family.setBrowserLabel(newFamily.browserLabel());
        family.setCreatedAt(createdAt);
        family.setIdleExpiresAt(at(newFamily.idleExpiresAt()));
        family.setAbsoluteExpiresAt(at(newFamily.absoluteExpiresAt()));
        family.setLastRotatedAt(createdAt);
        family.setLastActiveAt(createdAt);
        family = refreshTokenFamilyRepository.save(family);

        RefreshTokenEntity token = new RefreshTokenEntity();
        token.setUser(user);
        token.setFamily(family);
        token.setTokenHash(newFamily.tokenHash());
        token.setJti(newFamily.jti());
        token.setGeneration(newFamily.generation());
        token.setExpiresAt(at(newFamily.idleExpiresAt()));
        token.setCreatedAt(createdAt);
        refreshTokenRepository.save(token);

        recordEvent(
                user,
                family,
                "session_created",
                newFamily.trusted() ? "trusted_device" : "standard_session",
                newFamily.correlationId(),
                "{\"trusted\":" + newFamily.trusted() + ",\"deviceId\":\"" + device.getId() + "\"}");
    }

    @Override
    public List<ActiveSessionRecord> findActiveSessions(UUID userId, Instant now) {
        return refreshTokenFamilyRepository.findActiveByUserId(userId, at(now)).stream()
                .map(
                        f ->
                                new ActiveSessionRecord(
                                        f.getDevice().getId(),
                                        f.getId(),
                                        f.isTrusted(),
                                        f.getBrowserLabel(),
                                        instant(f.getDevice().getCreatedAt()),
                                        instant(f.getLastActiveAt()),
                                        instant(f.getIdleExpiresAt()),
                                        instant(f.getAbsoluteExpiresAt())))
                .toList();
    }

    @Override
    public Optional<UUID> findDeviceIdForFamily(UUID userId, UUID familyId) {
        if (userId == null || familyId == null) {
            return Optional.empty();
        }
        return refreshTokenFamilyRepository.findDeviceIdByFamilyIdAndUserId(familyId, userId);
    }

    @Override
    public Optional<List<UUID>> revokeDevice(
            UUID userId, UUID deviceId, Instant revokedAt, String reason, String correlationId) {
        Optional<AuthDeviceEntity> maybeDevice =
                authDeviceRepository.findByIdAndUserIdForUpdate(deviceId, userId);
        if (maybeDevice.isEmpty()) {
            return Optional.empty();
        }
        AuthDeviceEntity device = maybeDevice.get();
        List<UUID> revokedFamilies = refreshTokenFamilyRepository.findUnrevokedFamilyIdsByDeviceId(deviceId);
        OffsetDateTime revokedTime = at(revokedAt);
        if (device.getRevokedAt() == null) {
            device.setRevokedAt(revokedTime);
            device.setRevocationReason(reason);
            authDeviceRepository.save(device);
        }
        refreshTokenFamilyRepository.revokeActiveByDeviceId(deviceId, revokedTime, reason);
        refreshTokenRepository.revokeActiveByDeviceId(deviceId, revokedTime, reason);
        recordEvent(
                device.getUser(),
                null,
                "session_revoked",
                reason,
                correlationId,
                "{\"deviceId\":\"" + deviceId + "\"}");
        return Optional.of(revokedFamilies);
    }

    @Override
    public int revokeAllUserSessions(
            UUID userId, Instant revokedAt, String reason, String correlationId, String eventType) {
        OffsetDateTime revokedTime = at(revokedAt);
        int revokedDevices = authDeviceRepository.revokeAllByUserId(userId, revokedTime, reason);
        int revokedFamilies =
                refreshTokenFamilyRepository.revokeAllActiveByUserId(userId, revokedTime, reason);
        refreshTokenRepository.revokeAllActiveByUserId(userId, revokedTime, reason);
        var user = userJpaRepository.getReferenceById(userId);
        recordEvent(
                user,
                null,
                eventType != null ? eventType : "all_sessions_revoked",
                reason,
                correlationId,
                "{\"revokedFamilies\":" + revokedFamilies + "}");
        return Math.max(revokedDevices, revokedFamilies);
    }

    @Override
    public int revokeAllTrustedSessions(Instant revokedAt, String reason, String correlationId) {
        OffsetDateTime revokedTime = at(revokedAt);
        int devices = authDeviceRepository.revokeAllTrusted(revokedTime, reason);
        int families = refreshTokenFamilyRepository.revokeAllTrusted(revokedTime, reason);
        refreshTokenRepository.revokeAllTrusted(revokedTime, reason);
        return Math.max(devices, families);
    }

    @Override
    public void recordSecurityEvent(
            UUID userId,
            UUID familyId,
            String eventType,
            String reason,
            String correlationId,
            String metadata) {
        var user = userJpaRepository.getReferenceById(userId);
        RefreshTokenFamilyEntity family =
                familyId != null ? refreshTokenFamilyRepository.getReferenceById(familyId) : null;
        recordEvent(
                user,
                family,
                eventType,
                reason,
                correlationId,
                metadata != null && !metadata.isBlank() ? metadata : "{}");
    }

    private void saveReplay(
            UUID requestId,
            RefreshTokenEntity consumedToken,
            RefreshTokenFamilyEntity family,
            String keyVersion,
            byte[] nonce,
            byte[] ciphertext,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt) {
        RefreshRotationRequestEntity replay = new RefreshRotationRequestEntity();
        replay.setRequestId(requestId);
        replay.setConsumedToken(consumedToken);
        replay.setFamily(family);
        replay.setKeyVersion(keyVersion);
        replay.setNonce(nonce);
        replay.setCiphertext(ciphertext);
        replay.setCreatedAt(createdAt);
        replay.setExpiresAt(expiresAt);
        refreshRotationRequestRepository.save(replay);
    }

    private void recordEvent(
            kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity user,
            RefreshTokenFamilyEntity family,
            String eventType,
            String reason,
            String correlationId,
            String metadata) {
        AuthSecurityEventEntity event = new AuthSecurityEventEntity();
        event.setFamily(family);
        event.setUser(user);
        event.setEventType(eventType);
        event.setReason(reason);
        event.setCorrelationId(correlationId);
        event.setMetadata(metadata != null ? metadata : "{}");
        event.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        authSecurityEventRepository.save(event);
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
