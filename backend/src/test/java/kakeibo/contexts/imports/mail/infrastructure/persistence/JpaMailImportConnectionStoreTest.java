package kakeibo.contexts.imports.mail.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class JpaMailImportConnectionStoreTest {

  @Test
  void verificationSessionRoundTripsGmailInternalDateWithoutConsumingNonce() {
    MailImportConnectionRepository connections = mock(MailImportConnectionRepository.class);
    MailImportVerificationSessionRepository sessions =
        mock(MailImportVerificationSessionRepository.class);
    JpaMailImportConnectionStore store =
        new JpaMailImportConnectionStore(
            connections, sessions, mock(PlatformTransactionManager.class));
    UUID sessionId = UUID.randomUUID();
    OffsetDateTime internalDate = OffsetDateTime.parse("2026-08-08T23:00:00Z");
    MailImportVerificationSessionEntity entity = new MailImportVerificationSessionEntity();
    entity.setId(sessionId);
    entity.setConnectionId(UUID.randomUUID());
    entity.setMessageId("gmail-id");
    entity.setMessageInternalDate(internalDate);
    entity.setLinkFingerprint("f".repeat(64));
    entity.setExpiresAt(OffsetDateTime.parse("2026-08-09T00:10:00Z"));
    entity.setCreatedAt(OffsetDateTime.parse("2026-08-09T00:00:00Z"));
    when(sessions.findLockedById(sessionId)).thenReturn(Optional.of(entity));

    var session = store.lockVerification(sessionId).orElseThrow();
    store.update(
        new kakeibo.contexts.imports.mail.application.port.MailImportConnectionStore
            .VerificationSession(
            session.id(),
            session.connectionId(),
            session.messageId(),
            session.messageInternalDate(),
            session.linkFingerprint(),
            session.expiresAt(),
            OffsetDateTime.parse("2026-08-09T00:01:00Z")));

    assertThat(session.messageInternalDate()).isEqualTo(internalDate);
    assertThat(entity.getConsumedAt()).isEqualTo(OffsetDateTime.parse("2026-08-09T00:01:00Z"));
    assertThat(entity.getRedirectNonceConsumedAt()).isNull();
  }
}
