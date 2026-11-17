package kakeibo.contexts.identity.profile.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.PasswordHasher;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.platform.security.ReauthAction;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.platform.security.SessionRevokedEvent;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates profile and password mutations for an authenticated Identity user. */
@Service
public class ProfileCommandService {

    private static final String TARGET_CHANGE_PASSWORD = "users:me:password";

    private final IdentityUserRepository users;
    private final PasswordHasher passwordHasher;
    private final RefreshTokenRepository refreshTokens;
    private final ReauthVerifier reauthVerifier;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /** Creates the production profile command boundary with step-up verification and session revocation. */
    @Autowired
    public ProfileCommandService(
            IdentityUserRepository users,
            PasswordHasher passwordHasher,
            RefreshTokenRepository refreshTokens,
            ReauthVerifier reauthVerifier,
            ApplicationEventPublisher eventPublisher) {
        this(users, passwordHasher, refreshTokens, reauthVerifier, eventPublisher, Clock.systemUTC());
    }

    /** Legacy 2-arg test constructor retaining existing credential-validation unit tests. */
    ProfileCommandService(IdentityUserRepository users, PasswordHasher passwordHasher) {
        this(users, passwordHasher, null, null, null, Clock.systemUTC());
    }

    /** Full test constructor with explicit clock and reauth/revocation collaborators. */
    ProfileCommandService(
            IdentityUserRepository users,
            PasswordHasher passwordHasher,
            RefreshTokenRepository refreshTokens,
            ReauthVerifier reauthVerifier,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.users = users;
        this.passwordHasher = passwordHasher;
        this.refreshTokens = refreshTokens;
        this.reauthVerifier = reauthVerifier;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** Applies the existing optional-name and normalized-currency profile rules. */
    @Transactional
    public UserProfileResult updateProfile(UpdateProfileCommand command) {
        IdentityUser user = findUser(command.userId());
        String nextName = user.name();
        if (command.name() != null) {
            String trimmed = command.name().trim();
            nextName = trimmed.isEmpty() ? null : trimmed;
        }
        String nextBaseCurrency = user.baseCurrency();
        if (command.baseCurrency() != null) {
            String normalized = command.baseCurrency().trim().toUpperCase();
            if (!normalized.isEmpty()) {
                nextBaseCurrency = normalized;
            }
        }
        IdentityUser updated =
                users.save(
                        new IdentityUser(
                                user.id(),
                                user.email(),
                                nextName,
                                user.passwordHash(),
                                user.googleSubject(),
                                user.role(),
                                nextBaseCurrency,
                                user.createdAt(),
                                OffsetDateTime.now()));
        return UserProfileResult.from(updated);
    }

    /**
     * Replaces or sets a password after consuming a step-up re-authentication proof, locking the
     * user row, and revoking all active sessions in the same transaction.
     */
    @Transactional
    public void changePassword(ChangePasswordCommand command) {
        // Step 1: Lock the user row first so concurrent logins cannot validate or issue against
        // stale credentials while sessions are being invalidated.
        IdentityUser user =
                users
                        .lockById(command.userId())
                        .orElseThrow(() -> new NotFoundException("User not found"));

        final int minPasswordLength = 6;
        if (command.newPassword().length() < minPasswordLength) {
            throw new IllegalArgumentException(
                    "New password must be at least " + minPasswordLength + " characters");
        }
        if (user.passwordHash() != null
                && (command.currentPassword() == null
                        || command.currentPassword().isBlank()
                        || !passwordHasher.matches(command.currentPassword(), user.passwordHash()))) {
            throw new IllegalArgumentException("Current password is incorrect");
        }

        // Step 2: Require and consume single-use step-up proof before persisting credential changes.
        if (reauthVerifier != null) {
            reauthVerifier.consumeProofOrRequireReauth(
                    user.id(),
                    command.familyId(),
                    command.reauthProof(),
                    ReauthAction.CHANGE_PASSWORD,
                    TARGET_CHANGE_PASSWORD,
                    command.correlationId());
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        users.save(
                new IdentityUser(
                        user.id(),
                        user.email(),
                        user.name(),
                        passwordHasher.hash(command.newPassword()),
                        user.googleSubject(),
                        user.role(),
                        user.baseCurrency(),
                        user.createdAt(),
                        now));

        // Step 3: Revoke all sessions atomically with the password update and close open SSE streams
        // after transaction commit.
        if (refreshTokens != null) {
            refreshTokens.revokeAllUserSessions(
                    user.id(),
                    clock.instant(),
                    "password_changed",
                    command.correlationId(),
                    "password_changed_revoked_all");
        }
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SessionRevokedEvent(user.id(), null));
        }
    }

    /** Resolves the target aggregate or raises the profile workflow's stable not-found failure. */
    private IdentityUser findUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    /** Mutable profile fields for the authenticated user. */
    public record UpdateProfileCommand(UUID userId, String name, String baseCurrency) {}

    /** Current and replacement password inputs plus step-up proof metadata for password updates. */
    public record ChangePasswordCommand(
            UUID userId,
            UUID familyId,
            String currentPassword,
            String newPassword,
            String reauthProof,
            String correlationId) {

        /** Convenience constructor for unit tests without step-up proof metadata. */
        public ChangePasswordCommand(UUID userId, String currentPassword, String newPassword) {
            this(userId, null, currentPassword, newPassword, null, null);
        }
    }
}
