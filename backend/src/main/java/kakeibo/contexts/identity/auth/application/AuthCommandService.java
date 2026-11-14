package kakeibo.contexts.identity.auth.application;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.UserRegisteredEvent;
import kakeibo.contexts.identity.user.domain.DuplicateIdentityEmailException;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.platform.security.GoogleIdTokenVerifier;
import kakeibo.platform.security.GoogleIdTokenVerifier.GoogleIdentity;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates registration, login, Google login, refresh, and logout workflows. */
@Service
public class AuthCommandService {

    private static final int MIN_PASSWORD_LENGTH = 6;

    private final IdentityUserRepository users;
    private final ApplicationEventPublisher applicationEvents;
    private final PasswordHasher passwordHasher;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final RefreshTokenRotationService refreshTokens;
    private final AuthRateLimiter rateLimiter;

    /** Creates the authentication command boundary with explicit security collaborators. */
    public AuthCommandService(
            IdentityUserRepository users,
            ApplicationEventPublisher applicationEvents,
            PasswordHasher passwordHasher,
            GoogleIdTokenVerifier googleIdTokenVerifier,
            RefreshTokenRotationService refreshTokens,
            AuthRateLimiter rateLimiter) {
        this.users = users;
        this.applicationEvents = applicationEvents;
        this.passwordHasher = passwordHasher;
        this.googleIdTokenVerifier = googleIdTokenVerifier;
        this.refreshTokens = refreshTokens;
        this.rateLimiter = rateLimiter;
    }

    /** Registers a local user, provisions defaults, and issues the initial token family. */
    @Transactional
    public AuthResult register(RegisterCommand command) {
        rateLimiter.reserveRegistration(command.email(), command.clientIdentifier());
        String normalizedEmail = rateLimiter.normalizeEmail(command.email());
        if (users.findByEmail(normalizedEmail).isPresent()) {
            throw new AuthEmailAlreadyRegisteredException();
        }
        if (command.password().length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password too short");
        }
        OffsetDateTime now = OffsetDateTime.now();
        IdentityUser user;
        try {
            user =
                    users.save(
                            new IdentityUser(
                                    null,
                                    normalizedEmail,
                                    command.name(),
                                    passwordHasher.hash(command.password()),
                                    null,
                                    "USER",
                                    "VND",
                                    now,
                                    now));
        } catch (DuplicateIdentityEmailException exception) {
            throw new AuthEmailAlreadyRegisteredException();
        }
        applicationEvents.publishEvent(new UserRegisteredEvent(user.id(), command.locale()));
        return issueTokens(user);
    }

    /** Authenticates a local user and issues a new token family. */
    @Transactional
    public AuthResult login(LoginCommand command) {
        rateLimiter.reserveLogin(command.email());
        String normalizedEmail = rateLimiter.normalizeEmail(command.email());
        IdentityUser user =
                users.findByEmail(normalizedEmail).orElseThrow(AuthInvalidCredentialsException::new);
        if (!passwordHasher.matches(command.password(), user.passwordHash())) {
            throw new AuthInvalidCredentialsException();
        }
        AuthResult result = issueTokens(user);
        rateLimiter.resetLogin(normalizedEmail);
        return result;
    }

    /** Authenticates a Google identity, linking or creating the Identity user when required. */
    @Transactional
    public AuthResult googleLogin(GoogleLoginCommand command) {
        GoogleIdentity googleIdentity;
        try {
            googleIdentity = googleIdTokenVerifier.verify(command.idToken());
        } catch (IllegalArgumentException exception) {
            throw new AuthGoogleFailedException();
        }
        IdentityUser user =
                users
                        .findByGoogleSubject(googleIdentity.subject())
                        .orElseGet(() -> findOrCreateGoogleUser(googleIdentity, command.locale()));
        return issueTokens(user);
    }

    /** Rotates a refresh token while preserving the token-family replay contract. */
    @Transactional
    public AuthResult refresh(RefreshCommand command) {
        return toAuthResult(
                refreshTokens.rotate(
                        command.refreshToken(), command.rotationRequestId(), command.correlationId()));
    }

    /** Revokes the family identified by a non-empty refresh token. */
    @Transactional
    public void logout(LogoutCommand command) {
        if (command.refreshToken() == null || command.refreshToken().isBlank()) {
            return;
        }
        refreshTokens.revokeFamily(command.refreshToken(), "logout", null);
    }

    /** Issues the initial family for a successfully authenticated aggregate. */
    private AuthResult issueTokens(IdentityUser user) {
        return toAuthResult(refreshTokens.createFamily(user));
    }

    /** Maps the rotation result without altering any token or expiry value. */
    private AuthResult toAuthResult(RefreshTokenRotationService.IssuedTokenSet issued) {
        return new AuthResult(
                issued.userId(),
                issued.accessToken(),
                issued.refreshToken(),
                issued.tokenType(),
                issued.familyId(),
                issued.generation(),
                issued.accessTokenExpiresAt(),
                issued.idleExpiresAt(),
                issued.idleExpiresAt(),
                issued.absoluteExpiresAt());
    }

    /** Resolves an existing Google link or creates and provisions a new Google-backed user. */
    private IdentityUser findOrCreateGoogleUser(GoogleIdentity googleIdentity, String locale) {
        OffsetDateTime now = OffsetDateTime.now();
        return users
                .findByEmail(googleIdentity.email())
                .map(existing -> linkGoogleSubject(existing, googleIdentity.subject()))
                .orElseGet(() -> createGoogleUser(googleIdentity, locale, now));
    }

    /** Links an unlinked matching account while rejecting a conflicting Google identity. */
    private IdentityUser linkGoogleSubject(IdentityUser existing, String googleSubject) {
        if (existing.googleSubject() != null && !existing.googleSubject().equals(googleSubject)) {
            throw new IllegalArgumentException(
                    "Account is already linked to a different Google identity");
        }
        if (googleSubject.equals(existing.googleSubject())) {
            return existing;
        }
        return users.save(
                new IdentityUser(
                        existing.id(),
                        existing.email(),
                        existing.name(),
                        existing.passwordHash(),
                        googleSubject,
                        existing.role(),
                        existing.baseCurrency(),
                        existing.createdAt(),
                        OffsetDateTime.now()));
    }

    /** Persists and provisions a new Google-backed Identity user. */
    private IdentityUser createGoogleUser(
            GoogleIdentity googleIdentity, String locale, OffsetDateTime now) {
        IdentityUser created =
                users.save(
                        new IdentityUser(
                                null,
                                googleIdentity.email(),
                                googleIdentity.name(),
                                null,
                                googleIdentity.subject(),
                                "USER",
                                "VND",
                                now,
                                now));
        applicationEvents.publishEvent(new UserRegisteredEvent(created.id(), locale));
        return created;
    }

    /** Registration inputs, including the limiter's resolved client identifier. */
    public record RegisterCommand(
            String email, String password, String name, String locale, String clientIdentifier) {}

    /** Local-login credentials. */
    public record LoginCommand(String email, String password) {}

    /** Google identity token and locale used when provisioning a new account. */
    public record GoogleLoginCommand(String idToken, String locale) {}

    /** Refresh grant plus the idempotent rotation request identity. */
    public record RefreshCommand(String refreshToken, UUID rotationRequestId, String correlationId) {}

    /** Refresh token identifying the family to revoke. */
    public record LogoutCommand(String refreshToken) {}

    /** Complete token result consumed by direct and BFF delivery adapters. */
    public record AuthResult(
            UUID userId,
            String accessToken,
            String refreshToken,
            String tokenType,
            UUID familyId,
            int refreshTokenGeneration,
            Instant accessTokenExpiresAt,
            Instant refreshTokenExpiresAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {}
}
