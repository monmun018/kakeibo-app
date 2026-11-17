package kakeibo.contexts.identity.auth.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.platform.security.ReauthAction;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.platform.security.SessionRevokedEvent;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages user-scoped session inspection, single-device revocation, and global sign-out. */
@Service
public class SessionManagementService {

    private static final String TARGET_REVOKE_ALL = "sessions:revoke-all";

    private final RefreshTokenRepository refreshTokens;
    private final IdentityUserRepository users;
    private final ReauthVerifier reauthVerifier;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /** Creates the production session management service using UTC clock time. */
    @Autowired
    public SessionManagementService(
            RefreshTokenRepository refreshTokens,
            IdentityUserRepository users,
            ReauthVerifier reauthVerifier,
            ApplicationEventPublisher eventPublisher) {
        this(refreshTokens, users, reauthVerifier, eventPublisher, Clock.systemUTC());
    }

    /** Creates a session management service with an explicit clock for deterministic tests. */
    SessionManagementService(
            RefreshTokenRepository refreshTokens,
            IdentityUserRepository users,
            ReauthVerifier reauthVerifier,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.reauthVerifier = reauthVerifier;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** Lists all active device sessions belonging to {@code userId}, marking the caller's session. */
    @Transactional(readOnly = true)
    public List<UserSessionView> listActiveSessions(UUID userId, UUID currentFamilyId) {
        Instant now = clock.instant();
        UUID currentDeviceId =
                currentFamilyId != null
                        ? refreshTokens.findDeviceIdForFamily(userId, currentFamilyId).orElse(null)
                        : null;
        return refreshTokens.findActiveSessions(userId, now).stream()
                .map(
                        record ->
                                new UserSessionView(
                                        record.deviceId(),
                                        record.deviceId().equals(currentDeviceId),
                                        record.trusted(),
                                        record.browserLabel(),
                                        record.createdAt(),
                                        record.lastActiveAt(),
                                        record.idleExpiresAt(),
                                        record.absoluteExpiresAt()))
                .toList();
    }

    /**
     * Revokes one device owned by {@code userId}. Revoking the caller's own current device succeeds
     * immediately without step-up re-authentication; revoking any other device requires a fresh
     * single-use proof bound to {@code targetDeviceId}.
     */
    @Transactional
    public RevokeSessionResult revokeDeviceSession(
            UUID userId,
            UUID currentFamilyId,
            UUID targetDeviceId,
            String reauthProof,
            String correlationId) {
        UUID currentDeviceId =
                currentFamilyId != null
                        ? refreshTokens.findDeviceIdForFamily(userId, currentFamilyId).orElse(null)
                        : null;
        boolean revokingCurrent = targetDeviceId.equals(currentDeviceId);
        if (!revokingCurrent) {
            reauthVerifier.consumeProofOrRequireReauth(
                    userId,
                    currentFamilyId,
                    reauthProof,
                    ReauthAction.REVOKE_SESSION,
                    "session:revoke:" + targetDeviceId,
                    correlationId);
        }
        List<UUID> revokedFamilies =
                refreshTokens
                        .revokeDevice(
                                userId,
                                targetDeviceId,
                                clock.instant(),
                                revokingCurrent ? "user_logout_current" : "user_revoked_device",
                                correlationId)
                        .orElseThrow(() -> new NotFoundException("Session not found"));
        if (eventPublisher != null) {
            revokedFamilies.forEach(familyId -> eventPublisher.publishEvent(new SessionRevokedEvent(userId, familyId)));
        }
        return new RevokeSessionResult(targetDeviceId, revokingCurrent);
    }

    /**
     * Revokes all active sessions belonging to {@code userId} (including the current session)
     * after consuming a fresh step-up re-authentication proof.
     */
    @Transactional
    public int revokeAllSessions(
            UUID userId, UUID currentFamilyId, String reauthProof, String correlationId) {
        users.lockById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        reauthVerifier.consumeProofOrRequireReauth(
                userId,
                currentFamilyId,
                reauthProof,
                ReauthAction.REVOKE_ALL_SESSIONS,
                TARGET_REVOKE_ALL,
                correlationId);
        int count =
                refreshTokens.revokeAllUserSessions(
                        userId,
                        clock.instant(),
                        "user_revoked_all",
                        correlationId,
                        "all_sessions_revoked_by_user");
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SessionRevokedEvent(userId, null));
        }
        return count;
    }

    /** Revokes all active trusted sessions across users during a policy rollback. */
    @Transactional
    public int revokeAllTrustedSessions(String reason, String correlationId) {
        String effectiveReason =
                reason == null || reason.isBlank() ? "trusted_policy_rollback" : reason.trim();
        return refreshTokens.revokeAllTrustedSessions(clock.instant(), effectiveReason, correlationId);
    }

    /** Public session view returned to the authenticated owner. */
    public record UserSessionView(
            UUID deviceId,
            boolean current,
            boolean trusted,
            String browserLabel,
            Instant createdAt,
            Instant lastActiveAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {}

    /** Result of revoking a single device session. */
    public record RevokeSessionResult(UUID deviceId, boolean revokedCurrentSession) {}
}
