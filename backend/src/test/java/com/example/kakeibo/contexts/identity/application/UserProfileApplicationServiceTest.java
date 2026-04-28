package com.example.kakeibo.contexts.identity.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserProfileApplicationServiceTest {

    private final IdentityUserAccessPort identityUserAccessPort = mock(IdentityUserAccessPort.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

    private UserProfileApplicationService service;

    @BeforeEach
    void setUp() {
        service = new UserProfileApplicationService(identityUserAccessPort, passwordEncoder);
    }

    @Test
    void changePasswordRequiresCurrentPasswordForExistingPasswordUsers() {
        UUID userId = UUID.randomUUID();
        IdentityUser user = new IdentityUser(
                userId,
                "user@example.com",
                "User",
                "hashed-password",
                null,
                "USER",
                "VND",
                OffsetDateTime.now().minusDays(30),
                OffsetDateTime.now().minusDays(1));

        when(identityUserAccessPort.findById(userId)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword(new UserProfileApplicationService.ChangePasswordCommand(
                        userId,
                        "",
                        "new-password")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Current password is incorrect");
    }

    @Test
    void changePasswordAllowsInitialPasswordForGoogleOnlyUsers() {
        UUID userId = UUID.randomUUID();
        IdentityUser user = new IdentityUser(
                userId,
                "user@example.com",
                "User",
                null,
                "google-subject",
                "USER",
                "VND",
                OffsetDateTime.now().minusDays(30),
                OffsetDateTime.now().minusDays(1));

        when(identityUserAccessPort.findById(userId)).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("new-password")).thenReturn("encoded-password");

        assertThatCode(() -> service.changePassword(new UserProfileApplicationService.ChangePasswordCommand(
                        userId,
                        null,
                        "new-password")))
                .doesNotThrowAnyException();

        verify(identityUserAccessPort).save(any(IdentityUser.class));
    }
}
