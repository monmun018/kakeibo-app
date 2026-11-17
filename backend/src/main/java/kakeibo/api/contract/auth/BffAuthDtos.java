package kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request and response DTO contracts for internal BFF authentication endpoints. */
public class BffAuthDtos {

    /**
     * BFF registration request payload carrying credentials, optional profile metadata, client
     * identifier, and optional trusted-browser preference.
     */
    public record BffRegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 6) String password,
            @Size(max = 120) String name,
            @Size(max = 16) String locale,
            @NotBlank @Size(max = 255) String clientIdentifier,
            Boolean trustedDevice,
            @Size(max = 120) String browserLabel) {}

    /** BFF credential login request payload with optional trusted-browser preference. */
    public record BffLoginRequest(
            @Email @NotBlank String email,
            @NotBlank String password,
            Boolean trustedDevice,
            @Size(max = 120) String browserLabel) {}

    /** BFF Google Sign-In request payload carrying ID token, optional locale, and trusted preference. */
    public record BffGoogleLoginRequest(
            @NotBlank String idToken,
            @Size(max = 16) String locale,
            Boolean trustedDevice,
            @Size(max = 120) String browserLabel) {}

    /**
     * BFF refresh-token rotation request pairing the refresh token with an idempotent {@code
     * rotationRequestId} and caller purpose ({@code FOREGROUND} or {@code BACKGROUND}).
     */
    public record BffRefreshRequest(
            @NotBlank String refreshToken,
            @NotNull UUID rotationRequestId,
            @Size(max = 16) String purpose) {}

    /** BFF logout request payload carrying the refresh token to revoke. */
    public record BffLogoutRequest(@NotBlank String refreshToken) {}

    /** Internal policy-rollback request revoking all active trusted sessions across users. */
    public record BffRevokeTrustedRequest(@Size(max = 80) String reason) {}

    /** Internal policy-rollback result reporting how many trusted sessions were revoked. */
    public record BffRevokeTrustedResponse(int revokedCount) {}

    /**
     * BFF authentication token response including access/refresh tokens, expirations, device/policy
     * metadata, and rollover status.
     */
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
            long absoluteExpiresAt,
            UUID deviceId,
            boolean trusted,
            boolean rolledOver) {}
}
