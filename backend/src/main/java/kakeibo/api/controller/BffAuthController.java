package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;
import kakeibo.api.contract.auth.BffAuthDtos.BffAuthResponse;
import kakeibo.api.contract.auth.BffAuthDtos.BffGoogleLoginRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffLoginRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffLogoutRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffRefreshRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffRegisterRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffRevokeTrustedRequest;
import kakeibo.api.contract.auth.BffAuthDtos.BffRevokeTrustedResponse;
import kakeibo.contexts.identity.auth.application.AuthCommandService;
import kakeibo.contexts.identity.auth.application.AuthCommandService.AuthResult;
import kakeibo.contexts.identity.auth.application.AuthCommandService.GoogleLoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LogoutCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RefreshCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RegisterCommand;
import kakeibo.contexts.identity.auth.application.SessionManagementService;
import kakeibo.contexts.identity.auth.domain.BrowserLabelResolver;
import kakeibo.contexts.identity.auth.domain.RefreshPurpose;
import kakeibo.platform.observability.RequestCorrelationFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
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
    private final SessionManagementService sessionManagementService;
    private final String bffSharedSecret;

    /** Creates the BFF auth controller validating requests against {@code bffSharedSecret}. */
    @Autowired
    public BffAuthController(
            AuthCommandService authCommandService,
            SessionManagementService sessionManagementService,
            @Value("${app.security.bff.shared-secret}") String bffSharedSecret) {
        this.authCommandService = authCommandService;
        this.sessionManagementService = sessionManagementService;
        this.bffSharedSecret = bffSharedSecret;
    }

    /** Legacy 2-arg constructor retained for isolated unit tests. */
    BffAuthController(AuthCommandService authCommandService, String bffSharedSecret) {
        this(authCommandService, null, bffSharedSecret);
    }

    @PostMapping("/register")
    public BffAuthResponse register(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffRegisterRequest request,
            HttpServletRequest servletRequest) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.register(
                        new RegisterCommand(
                                request.email(),
                                request.password(),
                                request.name(),
                                request.locale(),
                                request.clientIdentifier(),
                                Boolean.TRUE.equals(request.trustedDevice()),
                                resolveBrowserLabel(request.browserLabel(), servletRequest),
                                correlationId(servletRequest))));
    }

    @PostMapping("/login")
    public BffAuthResponse login(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffLoginRequest request,
            HttpServletRequest servletRequest) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.login(
                        new LoginCommand(
                                request.email(),
                                request.password(),
                                Boolean.TRUE.equals(request.trustedDevice()),
                                resolveBrowserLabel(request.browserLabel(), servletRequest),
                                correlationId(servletRequest))));
    }

    @PostMapping("/google")
    public BffAuthResponse googleLogin(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffGoogleLoginRequest request,
            HttpServletRequest servletRequest) {
        requireBffSecret(secret);
        return toResponse(
                authCommandService.googleLogin(
                        new GoogleLoginCommand(
                                request.idToken(),
                                request.locale(),
                                Boolean.TRUE.equals(request.trustedDevice()),
                                resolveBrowserLabel(request.browserLabel(), servletRequest),
                                correlationId(servletRequest))));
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
                                correlationId(servletRequest),
                                parsePurpose(request.purpose()))));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @Valid @RequestBody BffLogoutRequest request,
            HttpServletRequest servletRequest) {
        requireBffSecret(secret);
        authCommandService.logout(
                new LogoutCommand(request.refreshToken(), correlationId(servletRequest)));
        return ResponseEntity.noContent().build();
    }

    /** Operational policy-rollback endpoint revoking all active trusted-device sessions. */
    @PostMapping("/sessions/revoke-trusted")
    public BffRevokeTrustedResponse revokeTrustedSessions(
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
            @RequestBody(required = false) BffRevokeTrustedRequest request,
            HttpServletRequest servletRequest) {
        requireBffSecret(secret);
        if (sessionManagementService == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Session management unavailable");
        }
        String reason = request != null ? request.reason() : null;
        int count =
                sessionManagementService.revokeAllTrustedSessions(
                        reason, correlationId(servletRequest));
        return new BffRevokeTrustedResponse(count);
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
                result.absoluteExpiresAt().toEpochMilli(),
                result.deviceId(),
                result.trusted(),
                result.rolledOver());
    }

    private RefreshPurpose parsePurpose(String rawPurpose) {
        if (rawPurpose == null || rawPurpose.isBlank()) {
            return RefreshPurpose.FOREGROUND;
        }
        String normalized = rawPurpose.trim().toUpperCase(Locale.ROOT);
        if ("BACKGROUND".equals(normalized)) {
            return RefreshPurpose.BACKGROUND;
        }
        if ("FOREGROUND".equals(normalized)) {
            return RefreshPurpose.FOREGROUND;
        }
        throw new IllegalArgumentException("Invalid refresh purpose: " + rawPurpose);
    }

    private String resolveBrowserLabel(String suppliedLabel, HttpServletRequest request) {
        String userAgent = request != null ? request.getHeader(HttpHeaders.USER_AGENT) : null;
        if ((suppliedLabel == null || suppliedLabel.isBlank())
                && (userAgent == null || userAgent.isBlank())) {
            return null;
        }
        return BrowserLabelResolver.resolve(suppliedLabel, userAgent);
    }

    private String correlationId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }
}
