package com.example.kakeibo.contexts.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.GoogleLoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.LoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.LogoutCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RegisterCommand;
import com.example.kakeibo.contexts.identity.application.port.DefaultCategoryProvisioningPort;
import com.example.kakeibo.contexts.identity.application.port.DuplicateIdentityEmailException;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import com.example.kakeibo.contexts.identity.application.port.PasswordResetTokenStorePort;
import com.example.kakeibo.platform.security.GoogleIdTokenVerifier;
import com.example.kakeibo.platform.security.GoogleIdTokenVerifier.GoogleIdentity;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private static final Instant ACCESS_EXPIRES_AT = Instant.parse("2026-07-12T01:00:00Z");
    private static final Instant REFRESH_EXPIRES_AT = Instant.parse("2026-07-19T00:00:00Z");
    private static final Instant ABSOLUTE_EXPIRES_AT = Instant.parse("2026-07-25T00:00:00Z");
    private static final UUID FAMILY_ID = UUID.fromString("90000000-0000-0000-0000-000000000009");

    private final IdentityUserAccessPort identityUserAccessPort = mock(IdentityUserAccessPort.class);
    private final DefaultCategoryProvisioningPort defaultCategoryProvisioningPort = mock(DefaultCategoryProvisioningPort.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final GoogleIdTokenVerifier googleIdTokenVerifier = mock(GoogleIdTokenVerifier.class);
    private final RefreshTokenRotationService refreshTokenRotationService = mock(RefreshTokenRotationService.class);
    private final PasswordResetTokenStorePort passwordResetTokenStorePort = mock(PasswordResetTokenStorePort.class);
    private final AuthRateLimiter authRateLimiter = mock(AuthRateLimiter.class);

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                identityUserAccessPort,
                defaultCategoryProvisioningPort,
                passwordEncoder,
                googleIdTokenVerifier,
                refreshTokenRotationService,
                passwordResetTokenStorePort,
                authRateLimiter,
                false);

        when(refreshTokenRotationService.createFamily(any(IdentityUser.class))).thenAnswer(invocation -> {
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
        when(authRateLimiter.normalizeEmail(any(String.class))).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            return email.trim().toLowerCase(java.util.Locale.ROOT);
        });
    }

    @Test
    void googleLoginReturnsTokensForLinkedUser() {
        UUID userId = UUID.randomUUID();
        IdentityUser linkedUser = new IdentityUser(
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
        when(identityUserAccessPort.findByGoogleSubject("google-subject")).thenReturn(Optional.of(linkedUser));

        AuthResult result = authService.googleLogin(new GoogleLoginCommand("google-id-token", "en"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        assertThat(result.refreshToken()).isEqualTo("refresh-token");
        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.accessTokenExpiresAt()).isEqualTo(ACCESS_EXPIRES_AT);
        assertThat(result.refreshTokenExpiresAt()).isEqualTo(REFRESH_EXPIRES_AT);
        verify(identityUserAccessPort, never()).save(any());
        verify(defaultCategoryProvisioningPort, never()).provisionDefaults(any(), any());
    }

    @Test
    void googleLoginLinksExistingEmailUser() {
        UUID userId = UUID.randomUUID();
        IdentityUser localUser = new IdentityUser(
                userId,
                "user@example.com",
                "Local User",
                "hashed-password",
                null,
                "USER",
                "VND",
                OffsetDateTime.now().minusDays(10),
                OffsetDateTime.now().minusDays(2));
        IdentityUser linkedUser = new IdentityUser(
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
        when(identityUserAccessPort.findByGoogleSubject("google-subject")).thenReturn(Optional.empty());
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.of(localUser));
        when(identityUserAccessPort.save(any())).thenReturn(linkedUser);

        AuthResult result = authService.googleLogin(new GoogleLoginCommand("google-id-token", "vi"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        verify(identityUserAccessPort).save(any(IdentityUser.class));
        verify(defaultCategoryProvisioningPort, never()).provisionDefaults(any(), any());
    }

    @Test
    void googleLoginCreatesUserAndProvisionsDefaults() {
        UUID userId = UUID.randomUUID();
        IdentityUser createdUser = new IdentityUser(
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
        when(identityUserAccessPort.findByGoogleSubject("google-subject")).thenReturn(Optional.empty());
        when(identityUserAccessPort.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(identityUserAccessPort.save(any())).thenReturn(createdUser);

        AuthResult result = authService.googleLogin(new GoogleLoginCommand("google-id-token", "ja"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        verify(defaultCategoryProvisioningPort).provisionDefaults(eq(userId), eq("ja"));
    }

    @Test
    void logoutDelegatesFamilyScopedRevocation() {
        authService.logout(new LogoutCommand("refresh-token"));

        verify(refreshTokenRotationService).revokeFamily("refresh-token", "logout", null);
    }

    @Test
    void duplicateRegistrationPreCheckUsesTypedFailure() {
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.of(localUser()));

        assertThatThrownBy(() -> authService.register(new RegisterCommand(
                " User@Example.COM ", "password", "User", "en", "203.0.113.9")))
                .isInstanceOf(AuthEmailAlreadyRegisteredException.class);

        verify(authRateLimiter).reserveRegistration(" User@Example.COM ", "203.0.113.9");
        verify(identityUserAccessPort).findByEmail("user@example.com");
        verify(identityUserAccessPort, never()).save(any());
    }

    @Test
    void registrationPersistsNormalizedEmail() {
        IdentityUser created = new IdentityUser(
                UUID.randomUUID(), "user@example.com", "User", "hash", null, "USER", "VND",
                OffsetDateTime.now(), OffsetDateTime.now());
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password")).thenReturn("hash");
        when(identityUserAccessPort.save(any())).thenReturn(created);

        authService.register(new RegisterCommand(
                " User@Example.COM ", "password", "User", "en", "203.0.113.9"));

        verify(identityUserAccessPort).save(org.mockito.ArgumentMatchers.argThat(
                user -> user.email().equals("user@example.com")));
    }

    @Test
    void uniqueEmailRaceUsesSameTypedFailureAsPreCheck() {
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password")).thenReturn("hash");
        when(identityUserAccessPort.save(any())).thenThrow(new DuplicateIdentityEmailException());

        assertThatThrownBy(() -> authService.register(new RegisterCommand(
                "user@example.com", "password", "User", "en", "203.0.113.9")))
                .isInstanceOf(AuthEmailAlreadyRegisteredException.class);
    }

    @Test
    void unknownEmailAndWrongPasswordUseSameTypedFailure() {
        when(identityUserAccessPort.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        IdentityUser user = localUser();
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", user.passwordHash())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginCommand("unknown@example.com", "wrong")))
                .isExactlyInstanceOf(AuthInvalidCredentialsException.class)
                .hasMessage("Authentication failed");
        assertThatThrownBy(() -> authService.login(new LoginCommand("user@example.com", "wrong")))
                .isExactlyInstanceOf(AuthInvalidCredentialsException.class)
                .hasMessage("Authentication failed");

        verify(authRateLimiter).reserveLogin("unknown@example.com");
        verify(authRateLimiter).reserveLogin("user@example.com");
        verify(authRateLimiter, never()).resetLogin(any());
    }

    @Test
    void successfulLoginResetsNormalizedEmailBucket() {
        IdentityUser user = localUser();
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", user.passwordHash())).thenReturn(true);

        AuthResult result = authService.login(new LoginCommand(" User@Example.COM ", "password"));

        assertThat(result.accessToken()).isEqualTo("access-token");
        verify(authRateLimiter).reserveLogin(" User@Example.COM ");
        verify(authRateLimiter).resetLogin("user@example.com");
    }

    @Test
    void tokenIssuanceFailureDoesNotResetLoginBucket() {
        IdentityUser user = localUser();
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", user.passwordHash())).thenReturn(true);
        when(refreshTokenRotationService.createFamily(user)).thenThrow(new IllegalStateException("token store unavailable"));

        assertThatThrownBy(() -> authService.login(new LoginCommand("user@example.com", "password")))
                .isExactlyInstanceOf(IllegalStateException.class);

        verify(authRateLimiter, never()).resetLogin(any());
    }

    @Test
    void googleVerifierFailureUsesTypedPublicFailure() {
        when(googleIdTokenVerifier.verify("secret-google-token"))
                .thenThrow(new IllegalArgumentException("provider token detail"));

        assertThatThrownBy(() -> authService.googleLogin(new GoogleLoginCommand("secret-google-token", "en")))
                .isExactlyInstanceOf(AuthGoogleFailedException.class)
                .hasMessage("Google authentication failed")
                .hasMessageNotContaining("provider");
    }

    @Test
    void googlePersistenceFailureIsNotDisguisedAsCredentialFailure() {
        when(googleIdTokenVerifier.verify("google-id-token"))
                .thenReturn(new GoogleIdentity("subject", "user@example.com", "User"));
        when(identityUserAccessPort.findByGoogleSubject("subject")).thenReturn(Optional.empty());
        when(identityUserAccessPort.findByEmail("user@example.com")).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("database unavailable")).when(identityUserAccessPort).save(any());

        assertThatThrownBy(() -> authService.googleLogin(new GoogleLoginCommand("google-id-token", "en")))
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
