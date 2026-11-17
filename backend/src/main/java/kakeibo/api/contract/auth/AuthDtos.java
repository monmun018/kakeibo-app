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
            @Size(max = 16) String locale,
            Boolean trustedDevice) {

        /** Convenience constructor without trusted-device flag for legacy callers/tests. */
        public RegisterRequest(String email, String password, String name, String locale) {
            this(email, password, name, locale, null);
        }
    }

    /** Credential login request payload carrying email, password, and optional trust preference. */
    public record LoginRequest(
            @Email @NotBlank String email,
            @NotBlank String password,
            Boolean trustedDevice) {

        /** Convenience constructor without trusted-device flag. */
        public LoginRequest(String email, String password) {
            this(email, password, null);
        }
    }

    /** Google Sign-In request payload carrying the ID token, optional locale, and trust preference. */
    public record GoogleLoginRequest(
            @NotBlank String idToken,
            @Size(max = 16) String locale,
            Boolean trustedDevice) {

        /** Convenience constructor without trusted-device flag. */
        public GoogleLoginRequest(String idToken, String locale) {
            this(idToken, locale, null);
        }
    }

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
