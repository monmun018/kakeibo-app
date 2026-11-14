package kakeibo.contexts.identity.auth.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.AuthCommandService.AuthResult;
import kakeibo.contexts.identity.auth.application.AuthCommandService.GoogleLoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LogoutCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RegisterCommand;
import kakeibo.contexts.identity.user.application.UserRegisteredEvent;
import kakeibo.contexts.identity.user.domain.DuplicateIdentityEmailException;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.platform.security.GoogleIdTokenVerifier;
import kakeibo.platform.security.GoogleIdTokenVerifier.GoogleIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.context.ApplicationEventPublisher;

class AuthCommandServiceTest {

    private static final Instant ACCESS_EXPIRES_AT = Instant.parse("2026-07-12T01:00:00Z");
    private static final Instant REFRESH_EXPIRES_AT = Instant.parse("2026-07-19T00:00:00Z");
    private static final Instant ABSOLUTE_EXPIRES_AT = Instant.parse("2026-07-25T00:00:00Z");
    private static final UUID FAMILY_ID = UUID.fromString("90000000-0000-0000-0000-000000000009");

    private final IdentityUserRepository identityUserRepository = mock(IdentityUserRepository.class);
    private final ApplicationEventPublisher applicationEvents = mock(ApplicationEventPublisher.class);
    private final PasswordHasher passwordEncoder = mock(PasswordHasher.class);
    private final GoogleIdTokenVerifier googleIdTokenVerifier = mock(GoogleIdTokenVerifier.class);
    private final RefreshTokenRotationService refreshTokenRotationService =
            mock(RefreshTokenRotationService.class);
    private final AuthRateLimiter authRateLimiter = mock(AuthRateLimiter.class);

    private AuthCommandService authCommandService;

    @BeforeEach
    void setUp() {
        authCommandService =
                new AuthCommandService(
                        identityUserRepository,
                        applicationEvents,
                        passwordEncoder,
                        googleIdTokenVerifier,
                        refreshTokenRotationService,
                        authRateLimiter);

        when(refreshTokenRotationService.createFamily(any(IdentityUser.class)))
                .thenAnswer(
                        invocation -> {
                            IdentityUser user = invocation.getArgument(0);
                            return new RefreshTokenRotationService.IssuedTokenSet(
                                    user.id(),
                                    "access-token",
                                    "refresh-token",
                                    "Bearer",
                                    FAMILY_ID,
                                    0,
                                    ACCESS_EXPIRES_AT,
                                    REFRESH_EXPIRES_AT,
                                    ABSOLUTE_EXPIRES_AT);
                        });
        when(authRateLimiter.normalizeEmail(any(String.class)))
                .thenAnswer(
                        invocation -> {
                            String email = invocation.getArgument(0);
                            return email.trim().toLowerCase(Locale.ROOT);
                        });
    }

    @Test
    void googleLoginReturnsTokensForLinkedUser() {
        UUID userId = UUID.randomUUID();
        IdentityUser linkedUser =
                new IdentityUser(
                        userId,
                        "user@example.com",
                        "Linked User",
                        null,
                        "google-subject",
                        "USER",
                        "VND",
                        OffsetDateTime.now().minusDays(5),
                        OffsetDateTime.now().minusDays(1));

        when(googleIdTokenVerifier.verify("google-id-token"))
                .thenReturn(new GoogleIdentity("google-subject", "user@example.com", "Linked User"));
        when(identityUserRepository.findByGoogleSubject("google-subject"))
                .thenReturn(Optional.of(linkedUser));

        AuthResult result =
                authCommandService.googleLogin(new GoogleLoginCommand("google-id-token", "en"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        assertThat(result.refreshToken()).isEqualTo("refresh-token");
        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.accessTokenExpiresAt()).isEqualTo(ACCESS_EXPIRES_AT);
        assertThat(result.refreshTokenExpiresAt()).isEqualTo(REFRESH_EXPIRES_AT);
        verify(identityUserRepository, never()).save(any());
        verify(applicationEvents, never()).publishEvent(any());
    }

    @Test
    void googleLoginLinksExistingEmailUser() {
        UUID userId = UUID.randomUUID();
        IdentityUser localUser =
                new IdentityUser(
                        userId,
                        "user@example.com",
                        "Local User",
                        "hashed-password",
                        null,
                        "USER",
                        "VND",
                        OffsetDateTime.now().minusDays(10),
                        OffsetDateTime.now().minusDays(2));
        IdentityUser linkedUser =
                new IdentityUser(
                        userId,
                        "user@example.com",
                        "Local User",
                        "hashed-password",
                        "google-subject",
                        "USER",
                        "VND",
                        localUser.createdAt(),
                        OffsetDateTime.now());

        when(googleIdTokenVerifier.verify("google-id-token"))
                .thenReturn(new GoogleIdentity("google-subject", "user@example.com", "Google Name"));
        when(identityUserRepository.findByGoogleSubject("google-subject")).thenReturn(Optional.empty());
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.of(localUser));
        when(identityUserRepository.save(any())).thenReturn(linkedUser);

        AuthResult result =
                authCommandService.googleLogin(new GoogleLoginCommand("google-id-token", "vi"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        verify(identityUserRepository).save(any(IdentityUser.class));
        verify(applicationEvents, never()).publishEvent(any());
    }

    @Test
    void googleLoginCreatesUserAndProvisionsDefaults() {
        UUID userId = UUID.randomUUID();
        IdentityUser createdUser =
                new IdentityUser(
                        userId,
                        "new@example.com",
                        "New User",
                        null,
                        "google-subject",
                        "USER",
                        "VND",
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(googleIdTokenVerifier.verify("google-id-token"))
                .thenReturn(new GoogleIdentity("google-subject", "new@example.com", "New User"));
        when(identityUserRepository.findByGoogleSubject("google-subject")).thenReturn(Optional.empty());
        when(identityUserRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(identityUserRepository.save(any())).thenReturn(createdUser);

        AuthResult result =
                authCommandService.googleLogin(new GoogleLoginCommand("google-id-token", "ja"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        verify(applicationEvents).publishEvent(new UserRegisteredEvent(userId, "ja"));
    }

    @Test
    void registerPublishesUserRegisteredEventBeforeTokenIssuance() {
        UUID userId = UUID.randomUUID();
        IdentityUser createdUser =
                new IdentityUser(
                        userId,
                        "new@example.com",
                        "New User",
                        "hashed",
                        null,
                        "USER",
                        "VND",
                        OffsetDateTime.now(),
                        OffsetDateTime.now());
        when(identityUserRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.hash("password123")).thenReturn("hashed");
        when(identityUserRepository.save(any())).thenReturn(createdUser);

        AuthResult result =
                authCommandService.register(
                        new RegisterCommand("New@Example.com", "password123", "New User", "vi", "127.0.0.1"));

        assertThat(result.userId()).isEqualTo(userId);
        verify(applicationEvents).publishEvent(new UserRegisteredEvent(userId, "vi"));
    }

    @Test
    void registrationAbortsWithoutIssuingTokensWhenUserRegisteredListenerFails() {
        UUID userId = UUID.randomUUID();
        IdentityUser createdUser =
                new IdentityUser(
                        userId,
                        "new@example.com",
                        "New User",
                        "hashed",
                        null,
                        "USER",
                        "VND",
                        OffsetDateTime.now(),
                        OffsetDateTime.now());
        when(identityUserRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.hash("password123")).thenReturn("hashed");
        when(identityUserRepository.save(any())).thenReturn(createdUser);
        doThrow(new IllegalStateException("category provisioning failed"))
                .when(applicationEvents)
                .publishEvent(new UserRegisteredEvent(userId, "vi"));

        assertThatThrownBy(
                        () ->
                                authCommandService.register(
                                        new RegisterCommand(
                                                "new@example.com", "password123", "New User", "vi", "127.0.0.1")))
                .isExactlyInstanceOf(IllegalStateException.class);

        verify(refreshTokenRotationService, never()).createFamily(any());
    }

    @Test
    void logoutDelegatesFamilyScopedRevocation() {
        authCommandService.logout(new LogoutCommand("refresh-token"));

        verify(refreshTokenRotationService).revokeFamily("refresh-token", "logout", null);
    }

    @Test
    void duplicateRegistrationPreCheckUsesTypedFailure() {
        when(identityUserRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(localUser()));

        assertThatThrownBy(
                        () ->
                                authCommandService.register(
                                        new RegisterCommand(
                                                " User@Example.COM ", "password", "User", "en", "203.0.113.9")))
                .isInstanceOf(AuthEmailAlreadyRegisteredException.class);

        verify(authRateLimiter).reserveRegistration(" User@Example.COM ", "203.0.113.9");
        verify(identityUserRepository).findByEmail("user@example.com");
        verify(identityUserRepository, never()).save(any());
    }

    @Test
    void registrationPersistsNormalizedEmail() {
        IdentityUser created =
                new IdentityUser(
                        UUID.randomUUID(),
                        "user@example.com",
                        "User",
                        "hash",
                        null,
                        "USER",
                        "VND",
                        OffsetDateTime.now(),
                        OffsetDateTime.now());
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.hash("password")).thenReturn("hash");
        when(identityUserRepository.save(any())).thenReturn(created);

        authCommandService.register(
                new RegisterCommand(" User@Example.COM ", "password", "User", "en", "203.0.113.9"));

        verify(identityUserRepository)
                .save(
                        ArgumentMatchers.argThat(user -> user.email().equals("user@example.com")));
    }

    @Test
    void uniqueEmailRaceUsesSameTypedFailureAsPreCheck() {
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.hash("password")).thenReturn("hash");
        when(identityUserRepository.save(any())).thenThrow(new DuplicateIdentityEmailException());

        assertThatThrownBy(
                        () ->
                                authCommandService.register(
                                        new RegisterCommand(
                                                "user@example.com", "password", "User", "en", "203.0.113.9")))
                .isInstanceOf(AuthEmailAlreadyRegisteredException.class);
    }

    @Test
    void unknownEmailAndWrongPasswordUseSameTypedFailure() {
        when(identityUserRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        IdentityUser user = localUser();
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", user.passwordHash())).thenReturn(false);

        assertThatThrownBy(
                        () -> authCommandService.login(new LoginCommand("unknown@example.com", "wrong")))
                .isExactlyInstanceOf(AuthInvalidCredentialsException.class)
                .hasMessage("Authentication failed");
        assertThatThrownBy(
                        () -> authCommandService.login(new LoginCommand("user@example.com", "wrong")))
                .isExactlyInstanceOf(AuthInvalidCredentialsException.class)
                .hasMessage("Authentication failed");

        verify(authRateLimiter).reserveLogin("unknown@example.com");
        verify(authRateLimiter).reserveLogin("user@example.com");
        verify(authRateLimiter, never()).resetLogin(any());
    }

    @Test
    void successfulLoginResetsNormalizedEmailBucket() {
        IdentityUser user = localUser();
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", user.passwordHash())).thenReturn(true);

        AuthResult result =
                authCommandService.login(new LoginCommand(" User@Example.COM ", "password"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        verify(authRateLimiter).reserveLogin(" User@Example.COM ");
        verify(authRateLimiter).resetLogin("user@example.com");
    }

    @Test
    void tokenIssuanceFailureDoesNotResetLoginBucket() {
        IdentityUser user = localUser();
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", user.passwordHash())).thenReturn(true);
        when(refreshTokenRotationService.createFamily(user))
                .thenThrow(new IllegalStateException("token store unavailable"));

        assertThatThrownBy(
                        () -> authCommandService.login(new LoginCommand("user@example.com", "password")))
                .isExactlyInstanceOf(IllegalStateException.class);

        verify(authRateLimiter, never()).resetLogin(any());
    }

    @Test
    void googleVerifierFailureUsesTypedPublicFailure() {
        when(googleIdTokenVerifier.verify("secret-google-token"))
                .thenThrow(new IllegalArgumentException("provider token detail"));

        assertThatThrownBy(
                        () ->
                                authCommandService.googleLogin(new GoogleLoginCommand("secret-google-token", "en")))
                .isExactlyInstanceOf(AuthGoogleFailedException.class)
                .hasMessage("Google authentication failed")
                .hasMessageNotContaining("provider");
    }

    @Test
    void googlePersistenceFailureIsNotDisguisedAsCredentialFailure() {
        when(googleIdTokenVerifier.verify("google-id-token"))
                .thenReturn(new GoogleIdentity("subject", "user@example.com", "User"));
        when(identityUserRepository.findByGoogleSubject("subject")).thenReturn(Optional.empty());
        when(identityUserRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("database unavailable"))
                .when(identityUserRepository)
                .save(any());

        assertThatThrownBy(
                        () -> authCommandService.googleLogin(new GoogleLoginCommand("google-id-token", "en")))
                .isExactlyInstanceOf(IllegalStateException.class);
    }

    private IdentityUser localUser() {
        OffsetDateTime now = OffsetDateTime.now();
        return new IdentityUser(
                UUID.randomUUID(),
                "user@example.com",
                "User",
                "hashed-password",
                null,
                "USER",
                "VND",
                now.minusDays(1),
                now);
    }
}
