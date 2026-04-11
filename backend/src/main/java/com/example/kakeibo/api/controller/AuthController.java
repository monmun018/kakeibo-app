package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.auth.AuthDtos.AuthResponse;
import com.example.kakeibo.api.contract.auth.AuthDtos.GoogleLoginRequest;
import com.example.kakeibo.api.contract.auth.AuthDtos.LoginRequest;
import com.example.kakeibo.api.contract.auth.AuthDtos.RefreshRequest;
import com.example.kakeibo.api.contract.auth.AuthDtos.RegisterRequest;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.ForgotPasswordCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.ForgotPasswordResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.GoogleLoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.LoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RefreshCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RegisterCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.ResetPasswordCommand;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.api.contract.auth.PasswordResetDtos.ForgotPasswordRequest;
import com.example.kakeibo.api.contract.auth.PasswordResetDtos.ForgotPasswordResponse;
import com.example.kakeibo.api.contract.auth.PasswordResetDtos.ResetPasswordRequest;
import com.example.kakeibo.platform.observability.MutationAction;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthApplicationService authApplicationService;

    public AuthController(AuthApplicationService authApplicationService) {
        this.authApplicationService = authApplicationService;
    }

    @PostMapping("/register")
    @MutationAction("auth.register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.ok(toResponse(authApplicationService.register(new RegisterCommand(
                request.email(),
                request.password(),
                request.name(),
                request.locale()))));
    }

    @PostMapping("/login")
    @MutationAction("auth.login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(toResponse(authApplicationService.login(new LoginCommand(
                request.email(),
                request.password()))));
    }

    @PostMapping("/google")
    @MutationAction("auth.google_login")
    public ResponseEntity<AuthResponse> googleLogin(@Valid @RequestBody GoogleLoginRequest request) {
        return ResponseEntity.ok(toResponse(authApplicationService.googleLogin(new GoogleLoginCommand(
                request.idToken(),
                request.locale()))));
    }

    @PostMapping("/refresh")
    @MutationAction("auth.refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(toResponse(authApplicationService.refresh(new RefreshCommand(request.refreshToken()))));
    }

    @PostMapping("/logout")
    @MutationAction("auth.logout")
    public ResponseEntity<Void> logout() {
        // Stateless access token; refresh token rotation handled on refresh. Clients should discard tokens.
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserPrincipal> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(principal);
    }

    @PostMapping("/forgot-password")
    @MutationAction("auth.forgot_password")
    public ResponseEntity<ForgotPasswordResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return ResponseEntity.ok(toResponse(authApplicationService.forgotPassword(new ForgotPasswordCommand(request.email()))));
    }

    @PostMapping("/reset-password")
    @MutationAction("auth.reset_password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authApplicationService.resetPassword(new ResetPasswordCommand(request.token(), request.newPassword()));
        return ResponseEntity.noContent().build();
    }

    private AuthResponse toResponse(AuthResult result) {
        return new AuthResponse(result.accessToken(), result.refreshToken(), result.tokenType());
    }

    private ForgotPasswordResponse toResponse(ForgotPasswordResult result) {
        return new ForgotPasswordResponse(result.resetToken());
    }
}
