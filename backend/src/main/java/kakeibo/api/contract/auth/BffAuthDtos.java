package kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request and response DTO contracts for internal BFF authentication endpoints. */
public class BffAuthDtos {
    /** BFF registration request payload carrying credentials, optional profile metadata, and client identifier. */
    public record BffRegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 6) String password,
            @Size(max = 120) String name,
            @Size(max = 16) String locale,
            @NotBlank @Size(max = 255) String clientIdentifier) {}

    /** BFF credential login request payload. */
    public record BffLoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

    /** BFF Google Sign-In request payload carrying ID token and optional preferred locale. */
    public record BffGoogleLoginRequest(@NotBlank String idToken, @Size(max = 16) String locale) {}

    /** BFF refresh-token rotation request pairing the refresh token with an idempotent {@code rotationRequestId}. */
    public record BffRefreshRequest(@NotBlank String refreshToken, @NotNull UUID rotationRequestId) {}

    /** BFF logout request payload carrying the refresh token to revoke. */
    public record BffLogoutRequest(@NotBlank String refreshToken) {}

    /** BFF authentication token response including access/refresh tokens, expirations, and rotation family metadata. */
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
