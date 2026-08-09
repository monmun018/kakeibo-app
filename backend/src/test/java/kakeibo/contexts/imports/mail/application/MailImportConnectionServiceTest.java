package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.MailImportConnectionStore;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MailImportConnectionServiceTest {

  private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID EXPIRED_SESSION_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000002");

  private final MailImportConnectionStore store = mock(MailImportConnectionStore.class);
  private final EmailInboxPort inbox = mock(EmailInboxPort.class);
  private MailImportConnectionService service;

  @BeforeEach
  void setUp() {
    MailImportProperties properties = enabledProperties();
    service =
        new MailImportConnectionService(
            store,
            inbox,
            properties,
            Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC));
  }

  @Test
  void generatedAliasIsTwentyBase32CharactersAndDoesNotContainUserId() {
    when(store.create(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenAnswer(
            invocation ->
                new MailImportConnectionStore.Connection(
                    UUID.randomUUID(),
                    USER_ID,
                    invocation.getArgument(1),
                    kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus.ADDRESS_ISSUED,
                    OffsetDateTime.parse("2026-08-09T00:00:00Z"),
                    null));
    assertThat(service.createOrGet(USER_ID).forwardingAddress())
        .matches("^kakeibo\\.dev\\+[A-Z2-7]{20}@gmail\\.com$")
        .doesNotContain(USER_ID.toString());
  }

  @Test
  void expiredSessionCannotBeConsumed() {
    when(store.lockVerification(EXPIRED_SESSION_ID))
        .thenReturn(
            java.util.Optional.of(
                new MailImportConnectionStore.VerificationSession(
                    EXPIRED_SESSION_ID,
                    UUID.randomUUID(),
                    null,
                    null,
                    OffsetDateTime.parse("2026-08-08T23:59:59Z"),
                    null)));

    assertThatThrownBy(() -> service.consumeVerificationRedirect(USER_ID, EXPIRED_SESSION_ID))
        .isInstanceOf(MailImportVerificationExpiredException.class);
  }

  @Test
  void ambiguousDeliveryEvidenceDoesNotResolveConnection() {
    EmailRoutingResolver resolver = new EmailRoutingResolver();

    assertThat(
            resolver.resolve(
                List.of(
                    "kakeibo.dev+ABCDEFGHJKMNPQRSTVW@gmail.com",
                    "kakeibo.dev+23456789ABCDEFGHJKM@gmail.com")))
        .isEmpty();
  }

  private MailImportProperties enabledProperties() {
    MailImportProperties properties = new MailImportProperties();
    properties.setEnabled(true);
    properties.setMailboxAddress("kakeibo.dev@gmail.com");
    properties.setOauthClientId("client-id");
    properties.setOauthClientSecret("client-secret");
    properties.setOauthRefreshToken("refresh-token");
    properties.setVerificationAllowedHosts(List.of("mail.google.com"));
    return properties;
  }
}
