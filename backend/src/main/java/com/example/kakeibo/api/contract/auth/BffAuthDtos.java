package com.example.kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class BffAuthDtos {

    private BffAuthDtos() {}

    public record RegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 6) String password,
            @Size(max = 120) String name,
            @Size(max = 16) String locale) {}

    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

    public record GoogleLoginRequest(@NotBlank String idToken, @Size(max = 16) String locale) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record LogoutRequest(String refreshToken) {}

    public record BffAuthResponse(
            UUID userId,
            String accessToken,
            String refreshToken,
            long accessTokenExpiresAt,
            long refreshTokenExpiresAt,
            String tokenType) {}
}
