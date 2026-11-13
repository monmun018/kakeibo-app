package kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request and response DTO contracts for password-reset endpoints. */
public class PasswordResetDtos {

    /** Request payload identifying the account email for password reset initiation. */
    public record ForgotPasswordRequest(@Email @NotBlank String email) {}

    /** Response payload returning the generated reset token for password reset initiation. */
    public record ForgotPasswordResponse(String resetToken) {}

    /** Request payload pairing a password-reset token with the validated new password. */
    public record ResetPasswordRequest(
            @NotBlank String token, @NotBlank @Size(min = 6) String newPassword) {}
}
