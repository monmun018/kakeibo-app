package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Verifies that the BFF exposes only same-origin nonce paths and server redirects. */
class MailImportBffControllerTest {
  private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID SESSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
  private static final String NONCE = "x".repeat(43);

  private MailConnectionCommandService connections;
  private MailImportBffController controller;

  @BeforeEach
  void setUp() {
    connections = mock(MailConnectionCommandService.class);
    controller = new MailImportBffController(connections, "test-bff-secret");
  }

  @Test
  void openIssuesOnlySameOriginNonceRedirectPath() {
    when(connections.createRedirectNonce(USER_ID, SESSION_ID)).thenReturn(NONCE);

    var response = controller.open(user(), "test-bff-secret", SESSION_ID);

    assertThat(response.redirectPath())
        .isEqualTo("/api/mail-import/verification/" + NONCE + "/redirect")
        .doesNotContain("https://");
    verify(connections).createRedirectNonce(USER_ID, SESSION_ID);
  }

  @Test
  void redirectConsumesNonceAndReturnsExternalUriOnlyAsLocationHeader() {
    when(connections.consumeRedirectNonce(USER_ID, NONCE))
        .thenReturn(URI.create("https://mail.google.com/verification"));

    var response = controller.redirect(user(), "test-bff-secret", NONCE);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FOUND);
    assertThat(response.getHeaders().getLocation())
        .isEqualTo(URI.create("https://mail.google.com/verification"));
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(response.getBody()).isNull();
    verify(connections).consumeRedirectNonce(USER_ID, NONCE);
  }

  @Test
  void rejectsMissingBffSecretBeforeOpeningCapability() {
    assertThatThrownBy(() -> controller.open(user(), null, SESSION_ID))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    verifyNoInteractions(connections);
  }

  private UserPrincipal user() {
    return new UserPrincipal(USER_ID, "user@example.test", "USER");
  }
}
