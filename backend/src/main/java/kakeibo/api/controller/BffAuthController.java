package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import kakeibo.api.contract.auth.BffAuthDtos.BffAuthResponse;
import kakeibo.api.contract.auth.BffAuthDtos.BffGoogleLoginRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffLoginRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffLogoutRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffRefreshRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffRegisterRequest;
import kakeibo.contexts.identity.auth.application.AuthCommandService;
import kakeibo.contexts.identity.auth.application.AuthCommandService.AuthResult;
import kakeibo.contexts.identity.auth.application.AuthCommandService.GoogleLoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LogoutCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RefreshCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RegisterCommand;
import kakeibo.platform.observability.RequestCorrelationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Internal BFF authentication REST boundary protected by the {@code X-BFF-Secret} shared secret
 * header.
 */
@RestController
@RequestMapping("/internal/bff/auth")
public class BffAuthController {
    private static final String BFF_SECRET_HEADER = "X-BFF-Secret";
    private final AuthCommandService authCommandService;
    private final String bffSharedSecret;

    /** Creates the BFF auth controller validating requests against {@code bffSharedSecret}. */
    public BffAuthController(
            AuthCommandService authCommandService,
            @Value("${app.security.bff.shared-secret}") String bffSharedSecret) {
        this.authCommandService = authCommandService;
        this.bffSharedSecret = bffSharedSecret;
    }

    @PostMapping("/register")
    public BffAuthResponse register(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffRegisterRequest request) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.register(
                        new RegisterCommand(
                                request.email(),
                                request.password(),
                                request.name(),
                                request.locale(),
                                request.clientIdentifier())));
    }

    @PostMapping("/login")
    public BffAuthResponse login(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffLoginRequest request) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.login(new LoginCommand(request.email(), request.password())));
    }

    @PostMapping("/google")
    public BffAuthResponse googleLogin(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffGoogleLoginRequest request) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.googleLogin(
                        new GoogleLoginCommand(request.idToken(), request.locale())));
    }

    @PostMapping("/refresh")
    public BffAuthResponse refresh(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffRefreshRequest request,
            HttpServletRequest servletRequest) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.refresh(
                        new RefreshCommand(
                                request.refreshToken(),
                                request.rotationRequestId(),
                                correlationId(servletRequest))));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffLogoutRequest request) {
        requireBffSecret(secret);
        authCommandService.logout(new LogoutCommand(request.refreshToken()));
        return ResponseEntity.noContent().build();
    }

    private void requireBffSecret(String supplied) {
        byte[] expected = bffSharedSecret.getBytes(StandardCharsets.UTF_8);
        byte[] actual = Optional.ofNullable(supplied).orElse("").getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid BFF credentials");
        }
    }

    private BffAuthResponse toResponse(AuthResult result) {
        return new BffAuthResponse(
                result.userId(),
                result.accessToken(),
                result.refreshToken(),
                result.accessTokenExpiresAt().toEpochMilli(),
                result.refreshTokenExpiresAt().toEpochMilli(),
                result.tokenType(),
                result.familyId(),
                result.refreshTokenGeneration(),
                result.idleExpiresAt().toEpochMilli(),
                result.absoluteExpiresAt().toEpochMilli());
    }

    private String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }
}
