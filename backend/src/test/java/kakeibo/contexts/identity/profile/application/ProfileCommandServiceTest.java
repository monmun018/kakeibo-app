package kakeibo.contexts.identity.profile.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.PasswordHasher;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProfileCommandServiceTest {

    private final IdentityUserRepository identityUserRepository = mock(IdentityUserRepository.class);
    private final PasswordHasher passwordEncoder = mock(PasswordHasher.class);

    private ProfileCommandService service;

    @BeforeEach
    void setUp() {
        service = new ProfileCommandService(identityUserRepository, passwordEncoder);
    }

    @Test
    void changePasswordRequiresCurrentPasswordForExistingPasswordUsers() {
        UUID userId = UUID.randomUUID();
        IdentityUser user =
                new IdentityUser(
                        userId,
                        "user@example.com",
                        "User",
                        "hashed-password",
                        null,
                        "USER",
                        "VND",
                        OffsetDateTime.now().minusDays(30),
                        OffsetDateTime.now().minusDays(1));

        when(identityUserRepository.lockById(userId)).thenReturn(Optional.of(user));

        assertThatThrownBy(
                        () ->
                                service.changePassword(
                                        new ProfileCommandService.ChangePasswordCommand(userId, "", "new-password")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Current password is incorrect");
    }

    @Test
    void changePasswordAllowsInitialPasswordForGoogleOnlyUsers() {
        UUID userId = UUID.randomUUID();
        IdentityUser user =
                new IdentityUser(
                        userId,
                        "user@example.com",
                        "User",
                        null,
                        "google-subject",
                        "USER",
                        "VND",
                        OffsetDateTime.now().minusDays(30),
                        OffsetDateTime.now().minusDays(1));

        when(identityUserRepository.lockById(userId)).thenReturn(Optional.of(user));
        when(passwordEncoder.hash("new-password")).thenReturn("encoded-password");

        assertThatCode(
                        () ->
                                service.changePassword(
                                        new ProfileCommandService.ChangePasswordCommand(userId, null, "new-password")))
                .doesNotThrowAnyException();

        verify(identityUserRepository).save(any(IdentityUser.class));
    }
}
