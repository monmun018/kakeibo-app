package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.auth.BffAuthDtos.BffAuthResponse;
import com.example.kakeibo.api.contract.auth.BffAuthDtos.BffGoogleLoginRequest;
import com.example.kakeibo.api.contract.auth.BffAuthDtos.BffLoginRequest;
import com.example.kakeibo.api.contract.auth.BffAuthDtos.BffLogoutRequest;
import com.example.kakeibo.api.contract.auth.BffAuthDtos.BffRefreshRequest;
import com.example.kakeibo.api.contract.auth.BffAuthDtos.BffRegisterRequest;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.GoogleLoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.LoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.LogoutCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RefreshCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RegisterCommand;
import com.example.kakeibo.platform.observability.RequestCorrelationFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/bff/auth")
public class BffAuthController {
  private static final String BFF_SECRET_HEADER = "X-BFF-Secret";
  private final AuthApplicationService authApplicationService;
  private final String bffSharedSecret;

  public BffAuthController(
      AuthApplicationService authApplicationService,
      @Value("${app.security.bff.shared-secret}") String bffSharedSecret) {
    this.authApplicationService = authApplicationService;
    this.bffSharedSecret = bffSharedSecret;
  }

  @PostMapping("/register")
  public BffAuthResponse register(
      @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
      @Valid @RequestBody BffRegisterRequest request) {
    requireBffSecret(secret);
    return toResponse(
        authApplicationService.register(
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
        authApplicationService.login(new LoginCommand(request.email(), request.password())));
  }

  @PostMapping("/google")
  public BffAuthResponse googleLogin(
      @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
      @Valid @RequestBody BffGoogleLoginRequest request) {
    requireBffSecret(secret);
    return toResponse(
        authApplicationService.googleLogin(
            new GoogleLoginCommand(request.idToken(), request.locale())));
  }

  @PostMapping("/refresh")
  public BffAuthResponse refresh(
      @RequestHeader(name = BFF_SECRET_HEADER, required = false) String secret,
      @Valid @RequestBody BffRefreshRequest request,
      HttpServletRequest servletRequest) {
    requireBffSecret(secret);
    return toResponse(
        authApplicationService.refresh(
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
    authApplicationService.logout(new LogoutCommand(request.refreshToken()));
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
