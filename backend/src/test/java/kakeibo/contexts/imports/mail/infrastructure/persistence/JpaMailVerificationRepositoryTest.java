package kakeibo.contexts.imports.mail.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class JpaMailVerificationRepositoryTest {

    @Test
    void verificationSessionReadRoundTripsGmailInternalDateWithoutConsumingNonce() {
        MailConnectionJpaRepository connections = mock(MailConnectionJpaRepository.class);
        MailVerificationSessionJpaRepository sessions =
                mock(MailVerificationSessionJpaRepository.class);
        JpaMailVerificationRepository repository =
                new JpaMailVerificationRepository(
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
        when(sessions.findById(sessionId)).thenReturn(Optional.of(entity));

        var session = repository.findVerification(sessionId).orElseThrow();

        assertThat(session.messageInternalDate()).isEqualTo(internalDate);
        assertThat(entity.getConsumedAt()).isNull();
        assertThat(entity.getRedirectNonceConsumedAt()).isNull();
    }
}
