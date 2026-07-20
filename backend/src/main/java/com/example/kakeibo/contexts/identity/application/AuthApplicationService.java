package com.example.kakeibo.contexts.identity.application;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuthApplicationService {

    private final AuthService authService;

    public AuthApplicationService(AuthService authService) {
        this.authService = authService;
    }

    public AuthResult register(RegisterCommand command) {
        return authService.register(command);
    }

    public AuthResult login(LoginCommand command) {
        return authService.login(command);
    }

    public AuthResult googleLogin(GoogleLoginCommand command) {
        return authService.googleLogin(command);
    }

    public AuthResult refresh(RefreshCommand command) {
        return authService.refresh(command);
    }

    public void logout(LogoutCommand command) {
        authService.logout(command);
    }

    public ForgotPasswordResult forgotPassword(ForgotPasswordCommand command) {
        return authService.forgotPassword(command);
    }

    public void resetPassword(ResetPasswordCommand command) {
        authService.resetPassword(command);
    }

    public record RegisterCommand(String email, String password, String name, String locale, String clientIdentifier) {}

    public record LoginCommand(String email, String password) {}

    public record GoogleLoginCommand(String idToken, String locale) {}

    public record RefreshCommand(String refreshToken, UUID rotationRequestId, String correlationId) {}

    public record LogoutCommand(String refreshToken) {}

    public record ForgotPasswordCommand(String email) {}

    public record ResetPasswordCommand(String token, String newPassword) {}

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

    public record ForgotPasswordResult(String resetToken) {}
}
