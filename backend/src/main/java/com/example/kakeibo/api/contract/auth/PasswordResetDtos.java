package com.example.kakeibo.api.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class PasswordResetDtos {

  public record ForgotPasswordRequest(@Email @NotBlank String email) {}

  public record ForgotPasswordResponse(String resetToken) {}

  public record ResetPasswordRequest(
      @NotBlank String token, @NotBlank @Size(min = 6) String newPassword) {}
}
