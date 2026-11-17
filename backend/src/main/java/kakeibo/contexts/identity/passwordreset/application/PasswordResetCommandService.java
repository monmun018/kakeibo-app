package kakeibo.contexts.identity.passwordreset.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import kakeibo.contexts.identity.auth.application.PasswordHasher;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetTokenRepository.PasswordResetTokenRecord;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.security.SessionRevokedEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates forgot-password token issuance and password-reset consumption with session revocation. */
@Service
public class PasswordResetCommandService {

    private final IdentityUserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordHasher passwordHasher;
    private final RefreshTokenRepository refreshTokens;
    private final ApplicationEventPublisher eventPublisher;
    private final boolean exposeResetToken;
    private final Clock clock;

    /** Creates the production workflow with configured reset-token behavior and session revocation. */
    @Autowired
    public PasswordResetCommandService(
            IdentityUserRepository users,
            PasswordResetTokenRepository tokens,
            PasswordHasher passwordHasher,
            RefreshTokenRepository refreshTokens,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.security.password-reset.expose-token:false}") boolean exposeResetToken) {
        this(
                users,
                tokens,
                passwordHasher,
                refreshTokens,
                eventPublisher,
                exposeResetToken,
                Clock.systemUTC());
    }

    /** Legacy 5-arg test constructor retaining deterministic expiry-boundary tests. */
    PasswordResetCommandService(
            IdentityUserRepository users,
            PasswordResetTokenRepository tokens,
            PasswordHasher passwordHasher,
            boolean exposeResetToken,
            Clock clock) {
        this(users, tokens, passwordHasher, null, null, exposeResetToken, clock);
    }

    /** Full test constructor with explicit clock, repository, and event publisher. */
    PasswordResetCommandService(
            IdentityUserRepository users,
            PasswordResetTokenRepository tokens,
            PasswordHasher passwordHasher,
            RefreshTokenRepository refreshTokens,
            ApplicationEventPublisher eventPublisher,
            boolean exposeResetToken,
            Clock clock) {
        this.users = users;
        this.tokens = tokens;
        this.passwordHasher = passwordHasher;
        this.refreshTokens = refreshTokens;
        this.eventPublisher = eventPublisher;
        this.exposeResetToken = exposeResetToken;
        this.clock = clock;
    }

    /** Expires prior tokens and creates a one-hour token without revealing unknown emails. */
    @Transactional
    public ForgotPasswordResult forgotPassword(ForgotPasswordCommand command) {
        var maybeUser = users.findByEmail(command.email());
        if (maybeUser.isEmpty()) {
            return new ForgotPasswordResult(null);
        }
        IdentityUser user = maybeUser.get();
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        tokens.expireOld(user.id(), now);
        String token = UuidGenerator.nextUuid().toString();
        tokens.save(new PasswordResetTokenRecord(null, user.id(), token, now.plusHours(1), false, now));
        return new ForgotPasswordResult(exposeResetToken ? token : null);
    }

    /**
     * Consumes a live reset token, replaces the password hash under user row lock, marks the token
     * used, and revokes all active user sessions in the same transaction.
     */
    @Transactional
    public void resetPassword(ResetPasswordCommand command) {
        PasswordResetTokenRecord token = findRequiredToken(command.token());
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (token.used() || token.expiresAt().isBefore(now)) {
            throw new IllegalArgumentException("Reset token expired or used");
        }
        IdentityUser user =
                users
                        .lockById(token.userId())
                        .orElseThrow(() -> new IllegalArgumentException("User not found"));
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
        tokens.save(
                new PasswordResetTokenRecord(
                        token.id(), token.userId(), token.token(), token.expiresAt(), true, token.createdAt()));
        if (refreshTokens != null) {
            refreshTokens.revokeAllUserSessions(
                    user.id(),
                    clock.instant(),
                    "password_reset",
                    null,
                    "password_reset_revoked_all");
        }
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SessionRevokedEvent(user.id(), null));
        }
    }

    private PasswordResetTokenRecord findRequiredToken(String rawToken) {
        return tokens
                .findByToken(rawToken)
                .orElseThrow(() -> new IllegalArgumentException("Invalid reset token"));
    }

    /** Email submitted to the enumeration-safe forgot-password workflow. */
    public record ForgotPasswordCommand(String email) {}

    /** Reset token and replacement password. */
    public record ResetPasswordCommand(String token, String newPassword) {}

    /** Optional development-only token exposure result. */
    public record ForgotPasswordResult(String resetToken) {}
}
