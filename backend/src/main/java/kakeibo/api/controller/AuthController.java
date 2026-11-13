package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import kakeibo.api.contract.auth.AuthDtos.AuthResponse;
import kakeibo.api.contract.auth.AuthDtos.GoogleLoginRequest;
import kakeibo.api.contract.auth.AuthDtos.LoginRequest;
import kakeibo.api.contract.auth.AuthDtos.RefreshRequest;
import kakeibo.api.contract.auth.AuthDtos.RegisterRequest;
import kakeibo.api.contract.auth.PasswordResetDtos.ForgotPasswordRequest;
import kakeibo.api.contract.auth.PasswordResetDtos.ForgotPasswordResponse;
import kakeibo.api.contract.auth.PasswordResetDtos.ResetPasswordRequest;
import kakeibo.contexts.identity.auth.application.AuthCommandService;
import kakeibo.contexts.identity.auth.application.AuthCommandService.AuthResult;
import kakeibo.contexts.identity.auth.application.AuthCommandService.GoogleLoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LogoutCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RefreshCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RegisterCommand;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetCommandService;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetCommandService.ForgotPasswordCommand;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetCommandService.ForgotPasswordResult;
import kakeibo.contexts.identity.passwordreset.application.PasswordResetCommandService.ResetPasswordCommand;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Public authentication REST boundary handling registration, credential/Google login, cookie-based
 * refresh token rotation, logout, and password-reset flows.
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private static final String REFRESH_COOKIE_NAME = "kakeibo_refresh";

    private final AuthCommandService authCommandService;
    private final PasswordResetCommandService passwordResetCommandService;
    private final long refreshCookieMaxAgeSeconds;
    private final boolean refreshCookieSecure;

    /** Creates the auth controller with authentication/reset services and refresh cookie settings. */
    public AuthController(
            AuthCommandService authCommandService,
            PasswordResetCommandService passwordResetCommandService,
            @Value(
                            "${app.security.refresh-cookie.max-age-seconds:${app.security.jwt.refresh-expiration-seconds}}")
                    long refreshCookieMaxAgeSeconds,
            @Value("${app.security.refresh-cookie.secure:false}") boolean refreshCookieSecure) {
        this.authCommandService = authCommandService;
        this.passwordResetCommandService = passwordResetCommandService;
        this.refreshCookieMaxAgeSeconds = refreshCookieMaxAgeSeconds;
        this.refreshCookieSecure = refreshCookieSecure;
    }

    @PostMapping("/register")
    @MutationAction("auth.register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request, HttpServletRequest servletRequest) {
        return authResponse(
                authCommandService.register(
                        new RegisterCommand(
                                request.email(),
                                request.password(),
                                request.name(),
                                request.locale(),
                                servletRequest.getRemoteAddr())));
    }

    @PostMapping("/login")
    @MutationAction("auth.login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return authResponse(
                authCommandService.login(new LoginCommand(request.email(), request.password())));
    }

    @PostMapping("/google")
    @MutationAction("auth.google_login")
    public ResponseEntity<AuthResponse> googleLogin(@Valid @RequestBody GoogleLoginRequest request) {
        return authResponse(
                authCommandService.googleLogin(
                        new GoogleLoginCommand(request.idToken(), request.locale())));
    }

    @PostMapping("/refresh")
    @MutationAction("auth.refresh")
    public ResponseEntity<AuthResponse> refresh(
            @RequestBody(required = false) RefreshRequest request,
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshCookie) {
        String refreshToken =
                request != null && request.refreshToken() != null && !request.refreshToken().isBlank()
                        ? request.refreshToken()
                        : refreshCookie;
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token is required");
        }
        AuthResult result =
                authCommandService.refresh(
                        new RefreshCommand(refreshToken, UuidGenerator.nextUuid(), null));
        return authResponse(result);
    }

    @PostMapping("/logout")
    @MutationAction("auth.logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshCookie) {
        authCommandService.logout(new LogoutCommand(refreshCookie));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, expireRefreshCookie().toString())
                .build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserPrincipal> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(principal);
    }

    @PostMapping("/forgot-password")
    @MutationAction("auth.forgot_password")
    public ResponseEntity<ForgotPasswordResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {
        return ResponseEntity.ok(
                toResponse(
                        passwordResetCommandService.forgotPassword(
                                new ForgotPasswordCommand(request.email()))));
    }

    @PostMapping("/reset-password")
    @MutationAction("auth.reset_password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetCommandService.resetPassword(
                new ResetPasswordCommand(request.token(), request.newPassword()));
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<AuthResponse> authResponse(AuthResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()).toString())
                .body(toResponse(result));
    }

    private AuthResponse toResponse(AuthResult result) {
        return new AuthResponse(result.accessToken(), result.tokenType());
    }

    private ResponseCookie refreshCookie(String refreshToken) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Lax")
                .path("/auth")
                .maxAge(refreshCookieMaxAgeSeconds)
                .build();
    }

    private ResponseCookie expireRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Lax")
                .path("/auth")
                .maxAge(0)
                .build();
    }

    private ForgotPasswordResponse toResponse(ForgotPasswordResult result) {
        return new ForgotPasswordResponse(result.resetToken());
    }
}
