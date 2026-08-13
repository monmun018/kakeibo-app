package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MailConnectionCommandServiceTest {

  private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID EXPIRED_SESSION_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000002");

  private final MailConnectionRepository connections = mock(MailConnectionRepository.class);
  private final MailVerificationRepository verifications = mock(MailVerificationRepository.class);
  private final EmailInboxPort inbox = mock(EmailInboxPort.class);
  private MailConnectionCommandService service;

  @BeforeEach
  void setUp() {
    MailImportProperties properties = enabledProperties();
    service =
        new MailConnectionCommandService(
            connections,
            verifications,
            inbox,
            properties,
            Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC));
  }

  @Test
  void generatedAliasIsTwentyBase32CharactersAndDoesNotContainUserId() {
    when(connections.create(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenAnswer(
            invocation ->
                new MailConnectionRepository.Connection(
                    UUID.randomUUID(),
                    USER_ID,
                    invocation.getArgument(1),
                    kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus.ADDRESS_ISSUED,
                    OffsetDateTime.parse("2026-08-09T00:00:00Z"),
                    null));
    assertThat(service.createOrGet(USER_ID).forwardingAddress())
        .matches("^mail-import\\+[A-Z2-7]{20}@example\\.invalid$")
        .doesNotContain(USER_ID.toString());
  }

  @Test
  void expiredSessionCannotBeConsumed() {
    when(verifications.findVerification(EXPIRED_SESSION_ID))
        .thenReturn(
            java.util.Optional.of(
                new MailVerificationRepository.VerificationSession(
                    EXPIRED_SESSION_ID,
                    UUID.randomUUID(),
                    null,
                    null,
                    null,
                    OffsetDateTime.parse("2026-08-08T23:59:59Z"),
                    null)));

    assertThatThrownBy(() -> service.consumeVerificationRedirect(USER_ID, EXPIRED_SESSION_ID))
        .isInstanceOf(MailImportVerificationExpiredException.class);
  }

  @Test
  void redirectCapabilityReturnsRawBase64UrlNonceButPersistsOnlyItsHash() {
    UUID sessionId = UUID.randomUUID();
    when(verifications.issueRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.eq(sessionId),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(true);

    String nonce = service.createRedirectNonce(USER_ID, sessionId);

    assertThat(nonce).matches("^[A-Za-z0-9_-]{43}$");
    verify(verifications)
        .issueRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.eq(sessionId),
            org.mockito.ArgumentMatchers.argThat(
                value -> !nonce.equals(value) && value.matches("[0-9a-f]{64}")),
            org.mockito.ArgumentMatchers.eq(OffsetDateTime.parse("2026-08-09T00:10:00Z")),
            org.mockito.ArgumentMatchers.eq(OffsetDateTime.parse("2026-08-09T00:00:00Z")));
  }

  @Test
  void capabilityIsConsumedBeforeGmailEvidenceIsRefetched() {
    String nonce = "A".repeat(43);
    var session = validSession();
    when(verifications.consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));
    when(connections.findConnection(session.connectionId()))
        .thenReturn(java.util.Optional.of(readyConnection(session.connectionId())));
    when(inbox.getMetadataBatch(List.of(session.messageId())))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of(session.messageId())))
        .thenReturn(List.of(email(alias(), session.messageInternalDate(), true)));
    when(verifications.transitionConsumedRedirect(
            USER_ID, session.id(), OffsetDateTime.parse("2026-08-09T00:00:00Z")))
        .thenReturn(java.util.Optional.of(readyConnection(session.connectionId())));

    assertThat(service.consumeRedirectNonce(USER_ID, nonce))
        .isEqualTo(java.net.URI.create("https://mail.google.com/verification"));

    var calls = inOrder(verifications, inbox);
    calls
        .verify(verifications)
        .consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any());
    calls.verify(inbox).getMetadataBatch(List.of(session.messageId()));
    calls.verify(inbox).getRawMessageBatch(List.of(session.messageId()));
  }

  @Test
  void verificationCheckFetchesMetadataBeforeTheOnlyEligibleRawMessage() {
    var connection = readyConnection();
    var session = validSession();
    when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));
    when(inbox.search(org.mockito.ArgumentMatchers.any()))
        .thenReturn(
            new kakeibo.contexts.imports.mail.application.port.EmailPage(
                List.of("gmail-id"), null));
    when(inbox.getMetadataBatch(List.of("gmail-id")))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of("gmail-id")))
        .thenReturn(List.of(email(alias(), session.messageInternalDate(), true)));
    when(verifications.recordVerificationIfCurrent(
            org.mockito.ArgumentMatchers.eq(connection),
            org.mockito.ArgumentMatchers.eq("gmail-id"),
            org.mockito.ArgumentMatchers.eq(session.messageInternalDate()),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));

    assertThat(service.checkVerification(USER_ID).found()).isTrue();

    var calls = inOrder(inbox);
    calls.verify(inbox).getMetadataBatch(List.of("gmail-id"));
    calls.verify(inbox).getRawMessageBatch(List.of("gmail-id"));
  }

  @Test
  void doesNotReissueCapabilityAfterThePreviouslyIssuedCapabilityWasConsumed() {
    UUID sessionId = UUID.randomUUID();
    when(verifications.issueRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.eq(sessionId),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(false);

    assertThatThrownBy(() -> service.createRedirectNonce(USER_ID, sessionId))
        .isInstanceOf(MailImportVerificationNotFoundException.class);
  }

  @Test
  void ambiguousDeliveryEvidenceDoesNotResolveConnection() {
    EmailRoutingResolver resolver = new EmailRoutingResolver();

    assertThat(
            resolver.resolve(
                List.of(
                    "mail-import+ABCDEFGHJKMNPQRSTVW@example.invalid",
                    "mail-import+23456789ABCDEFGHJKM@example.invalid")))
        .isEmpty();
  }

  @Test
  void consumedNonceRejectsChangedRawAliasAfterMatchingMetadata() {
    var session = validSession();
    when(verifications.consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));
    when(connections.findConnection(session.connectionId()))
        .thenReturn(java.util.Optional.of(readyConnection()));
    when(inbox.getMetadataBatch(List.of(session.messageId())))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of(session.messageId())))
        .thenReturn(
            List.of(
                email(
                    "mail-import+OTHER234567ABCDEFGHJK@example.invalid",
                    session.messageInternalDate(),
                    true)));

    assertThatThrownBy(() -> service.consumeRedirectNonce(USER_ID, "A".repeat(43)))
        .isInstanceOf(MailImportVerificationNotFoundException.class);

    verify(verifications)
        .consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any());
    verify(inbox).getRawMessageBatch(List.of(session.messageId()));
    verify(verifications, never())
        .transitionConsumedRedirect(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void consumedNonceRejectsChangedRawTimestampAfterMatchingMetadata() {
    var session = validSession();
    when(verifications.consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));
    when(connections.findConnection(session.connectionId()))
        .thenReturn(java.util.Optional.of(readyConnection()));
    when(inbox.getMetadataBatch(List.of(session.messageId())))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of(session.messageId())))
        .thenReturn(List.of(email(alias(), session.messageInternalDate().minusSeconds(1), true)));

    assertThatThrownBy(() -> service.consumeRedirectNonce(USER_ID, "A".repeat(43)))
        .isInstanceOf(MailImportVerificationNotFoundException.class);

    verify(verifications)
        .consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any());
    verify(inbox).getRawMessageBatch(List.of(session.messageId()));
    verify(verifications, never())
        .transitionConsumedRedirect(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void consumeRevalidatedMessageOnceAndPersistsOnlyConsumedState() {
    var session = validSession();
    when(verifications.findVerification(session.id())).thenReturn(java.util.Optional.of(session));
    when(verifications.consumeVerificationRedirect(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.eq(session.id()),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));
    when(connections.findConnection(session.connectionId()))
        .thenReturn(java.util.Optional.of(readyConnection()));
    when(inbox.getMetadataBatch(List.of(session.messageId())))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of(session.messageId())))
        .thenReturn(List.of(email(alias(), session.messageInternalDate(), true)));
    when(verifications.transitionConsumedRedirect(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.eq(session.id()),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(readyConnection()));

    assertThat(service.consumeVerificationRedirect(USER_ID, session.id()))
        .isEqualTo(java.net.URI.create("https://mail.google.com/verification"));

    verify(verifications)
        .transitionConsumedRedirect(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.eq(session.id()),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void consumedNonceRejectsChangedRawLinkAfterMatchingMetadata() {
    var session = validSession();
    when(verifications.consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));
    when(connections.findConnection(session.connectionId()))
        .thenReturn(java.util.Optional.of(readyConnection()));
    when(inbox.getMetadataBatch(List.of(session.messageId())))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of(session.messageId())))
        .thenReturn(
            List.of(
                email(
                    alias(),
                    session.messageInternalDate(),
                    true,
                    "https://mail.google.com/changed-verification")));

    assertThatThrownBy(() -> service.consumeRedirectNonce(USER_ID, "A".repeat(43)))
        .isInstanceOf(MailImportVerificationNotFoundException.class);

    verify(verifications)
        .consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any());
    verify(inbox).getRawMessageBatch(List.of(session.messageId()));
    verify(verifications, never())
        .transitionConsumedRedirect(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void consumedNonceRejectsUntrustedRawAuthenticationEvidenceAfterMatchingMetadata() {
    var session = validSession();
    when(verifications.consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(java.util.Optional.of(session));
    when(connections.findConnection(session.connectionId()))
        .thenReturn(java.util.Optional.of(readyConnection()));
    when(inbox.getMetadataBatch(List.of(session.messageId())))
        .thenReturn(List.of(metadata(alias(), session.messageInternalDate())));
    when(inbox.getRawMessageBatch(List.of(session.messageId())))
        .thenReturn(List.of(email(alias(), session.messageInternalDate(), false)));

    assertThatThrownBy(() -> service.consumeRedirectNonce(USER_ID, "A".repeat(43)))
        .isInstanceOf(MailImportVerificationNotFoundException.class);

    verify(verifications)
        .consumeRedirectNonce(
            org.mockito.ArgumentMatchers.eq(USER_ID),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any());
    verify(inbox).getRawMessageBatch(List.of(session.messageId()));
    verify(verifications, never())
        .transitionConsumedRedirect(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
  }

  private MailVerificationRepository.VerificationSession validSession() {
    return new MailVerificationRepository.VerificationSession(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "gmail-id",
        OffsetDateTime.parse("2026-08-08T23:00:00Z"),
        "0f43c80505d6266071040566ccd53c1b42d8837b1be04aa6ee2ec97e586f7182",
        OffsetDateTime.parse("2026-08-09T00:10:00Z"),
        null);
  }

  private MailConnectionRepository.Connection readyConnection() {
    return readyConnection(UUID.randomUUID());
  }

  private MailConnectionRepository.Connection readyConnection(UUID connectionId) {
    return new MailConnectionRepository.Connection(
        connectionId,
        USER_ID,
        "ABCDEFGHJKMNPQRSTVWZ",
        kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus.VERIFICATION_READY,
        OffsetDateTime.parse("2026-08-08T22:00:00Z"),
        null);
  }

  private ExternalEmail email(String recipient, OffsetDateTime internalDate, boolean trusted) {
    return email(recipient, internalDate, trusted, "https://mail.google.com/verification");
  }

  private ExternalEmail email(
      String recipient, OffsetDateTime internalDate, boolean trusted, String verificationLink) {
    return new ExternalEmail(
        "gmail-id",
        internalDate,
        List.of(recipient),
        new HeaderAuthenticationEvidence(
            trusted ? "forwarding-noreply@google.com" : "attacker@example.test",
            List.of("Authentication-Results"),
            "google.com",
            trusted,
            trusted,
            trusted,
            !trusted),
        "source",
        "subject",
        verificationLink,
        null);
  }

  private ExternalEmailMetadata metadata(String recipient, OffsetDateTime internalDate) {
    return new ExternalEmailMetadata("gmail-id", internalDate, List.of(recipient), 100, null);
  }

  private String alias() {
    return "mail-import+ABCDEFGHJKMNPQRSTVWZ@example.invalid";
  }

  private MailImportProperties enabledProperties() {
    MailImportProperties properties = new MailImportProperties();
    properties.setEnabled(true);
    properties.setMailboxAddress("mail-import@example.invalid");
    properties.setOauthClientId("client-id");
    properties.setOauthClientSecret("client-secret");
    properties.setOauthRefreshToken("refresh-token");
    properties.setVerificationAllowedHosts(List.of("mail.google.com"));
    return properties;
  }
}
