package kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public class BffAuthDtos {
    public record BffRegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 6) String password,
            @Size(max = 120) String name,
            @Size(max = 16) String locale,
            @NotBlank @Size(max = 255) String clientIdentifier) {}

    public record BffLoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

    public record BffGoogleLoginRequest(@NotBlank String idToken, @Size(max = 16) String locale) {}

    public record BffRefreshRequest(@NotBlank String refreshToken, @NotNull UUID rotationRequestId) {}

    public record BffLogoutRequest(@NotBlank String refreshToken) {}

    public record BffAuthResponse(
            UUID userId,
            String accessToken,
            String refreshToken,
            long accessTokenExpiresAt,
            long refreshTokenExpiresAt,
            String tokenType,
            UUID familyId,
            int refreshTokenGeneration,
            long idleExpiresAt,
            long absoluteExpiresAt) {}
}
