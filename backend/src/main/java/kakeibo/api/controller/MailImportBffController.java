package kakeibo.api.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.UUID;
import kakeibo.api.contract.mailimport.BffMailImportDtos.RedirectPathResponse;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** BFF-only bridge which prevents an external verification URI entering browser JSON. */
@RestController
@RequestMapping("/internal/bff/mail-import/verification")
public class MailImportBffController {
  private static final String BFF_SECRET_HEADER = "X-BFF-Secret";
  private final MailConnectionCommandService connections;
  private final String secret;

  public MailImportBffController(
      MailConnectionCommandService connections,
      @Value("${app.security.bff.shared-secret}") String secret) {
    this.connections = connections;
    this.secret = secret;
  }

  @PostMapping("/{sessionId}/open")
  public RedirectPathResponse open(
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestHeader(name = BFF_SECRET_HEADER, required = false) String supplied,
      @PathVariable UUID sessionId) {
    requireSecret(supplied);
    String nonce = connections.createRedirectNonce(principal.id(), sessionId);
    return new RedirectPathResponse("/api/mail-import/verification/" + nonce + "/redirect");
  }

  @GetMapping("/redirect/{nonce}")
  public ResponseEntity<Void> redirect(
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestHeader(name = BFF_SECRET_HEADER, required = false) String supplied,
      @PathVariable String nonce) {
    requireSecret(supplied);
    return ResponseEntity.status(HttpStatus.FOUND)
        .header(
            HttpHeaders.LOCATION,
            connections.consumeRedirectNonce(principal.id(), nonce).toString())
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .build();
  }

  private void requireSecret(String supplied) {
    if (!MessageDigest.isEqual(
        secret.getBytes(StandardCharsets.UTF_8),
        Optional.ofNullable(supplied).orElse("").getBytes(StandardCharsets.UTF_8)))
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid BFF credentials");
  }
}
