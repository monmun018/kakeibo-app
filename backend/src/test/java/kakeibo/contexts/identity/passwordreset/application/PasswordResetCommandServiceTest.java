package kakeibo.contexts.identity.passwordreset.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.PasswordHasher;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetCommandService.ForgotPasswordCommand;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetCommandService.ResetPasswordCommand;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetTokenRepository.PasswordResetTokenRecord;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PasswordResetCommandServiceTest {

    private static final Instant NOW = Instant.parse("2026-08-12T03:00:00Z");
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final long RESET_TOKEN_LIFETIME_SECONDS = 3600L;

    private final IdentityUserRepository users = mock(IdentityUserRepository.class);
    private final PasswordResetTokenRepository tokens = mock(PasswordResetTokenRepository.class);
    private final PasswordHasher passwordHasher = mock(PasswordHasher.class);
    private PasswordResetCommandService service;

    @BeforeEach
    void setUp() {
        service =
                new PasswordResetCommandService(
                        users, tokens, passwordHasher, true, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void unknownEmailReturnsTheSameEmptySuccessWithoutCreatingAToken() {
        when(users.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        var result = service.forgotPassword(new ForgotPasswordCommand("missing@example.com"));

        assertThat(result.resetToken()).isNull();
        verify(tokens, never()).save(any());
    }

    @Test
    void forgotPasswordExpiresPriorTokensAndCreatesAOneHourToken() {
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user("old-hash")));
        when(tokens.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.forgotPassword(new ForgotPasswordCommand("user@example.com"));

        ArgumentCaptor<PasswordResetTokenRecord> saved =
                ArgumentCaptor.forClass(PasswordResetTokenRecord.class);
        verify(tokens).expireOld(USER_ID, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().token()).isEqualTo(result.resetToken());
        assertThat(saved.getValue().expiresAt())
                .isEqualTo(
                        OffsetDateTime.ofInstant(
                                NOW.plusSeconds(RESET_TOKEN_LIFETIME_SECONDS), ZoneOffset.UTC));
        assertThat(saved.getValue().used()).isFalse();
    }

    @Test
    void resetPasswordReplacesTheHashAndMarksTheTokenUsed() {
        PasswordResetTokenRecord token =
                new PasswordResetTokenRecord(
                        UUID.randomUUID(),
                        USER_ID,
                        "reset-token",
                        OffsetDateTime.ofInstant(NOW.plusSeconds(1), ZoneOffset.UTC),
                        false,
                        OffsetDateTime.ofInstant(NOW.minusSeconds(30), ZoneOffset.UTC));
        when(tokens.findByToken("reset-token")).thenReturn(Optional.of(token));
        when(users.lockById(USER_ID)).thenReturn(Optional.of(user("old-hash")));
        when(passwordHasher.hash("new-password")).thenReturn("new-hash");

        service.resetPassword(new ResetPasswordCommand("reset-token", "new-password"));

        ArgumentCaptor<IdentityUser> savedUser = ArgumentCaptor.forClass(IdentityUser.class);
        verify(users).save(savedUser.capture());
        assertThat(savedUser.getValue().passwordHash()).isEqualTo("new-hash");
        ArgumentCaptor<PasswordResetTokenRecord> savedToken =
                ArgumentCaptor.forClass(PasswordResetTokenRecord.class);
        verify(tokens).save(savedToken.capture());
        assertThat(savedToken.getValue().used()).isTrue();
    }

    @Test
    void resetPasswordPreservesExpiredTokenFailure() {
        PasswordResetTokenRecord token =
                new PasswordResetTokenRecord(
                        UUID.randomUUID(),
                        USER_ID,
                        "reset-token",
                        OffsetDateTime.ofInstant(NOW.minusSeconds(1), ZoneOffset.UTC),
                        false,
                        OffsetDateTime.ofInstant(NOW.minusSeconds(30), ZoneOffset.UTC));
        when(tokens.findByToken("reset-token")).thenReturn(Optional.of(token));

        assertThatThrownBy(
                        () -> service.resetPassword(new ResetPasswordCommand("reset-token", "new-password")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Reset token expired or used");
    }

    private IdentityUser user(String passwordHash) {
        OffsetDateTime now = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);
        return new IdentityUser(
                USER_ID,
                "user@example.com",
                "User",
                passwordHash,
                null,
                "USER",
                "VND",
                now.minusDays(1),
                now);
    }
}
