package kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request and response DTO contracts for public authentication endpoints. */
public class AuthDtos {

    /** Registration request payload with required credentials and optional profile name and locale. */
    public record RegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 6) String password,
            @Size(max = 120) String name,
            @Size(max = 16) String locale) {}

    /** Credential login request payload carrying email and password. */
    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

    /** Google Sign-In request payload carrying the ID token and optional preferred locale. */
    public record GoogleLoginRequest(@NotBlank String idToken, @Size(max = 16) String locale) {}

    /** Refresh-token exchange request payload. */
    public record RefreshRequest(@NotBlank String refreshToken) {}

    /** Authentication token response defaulting {@code tokenType} to {@code Bearer}. */
    public record AuthResponse(String accessToken, String tokenType) {
        /** Creates an {@link AuthResponse} with {@code tokenType} defaulted to {@code Bearer}. */
        public AuthResponse(String accessToken) {
            this(accessToken, "Bearer");
        }
    }
}
