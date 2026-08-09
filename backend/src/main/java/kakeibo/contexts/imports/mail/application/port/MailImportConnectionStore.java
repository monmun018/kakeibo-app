package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;

/** Persistence capability required by connection onboarding without exposing JPA types. */
public interface MailImportConnectionStore {
  Optional<Connection> findCurrent(UUID userId);

  Optional<Connection> lockConnection(UUID connectionId);

  Connection create(UUID userId, String importId, OffsetDateTime createdAt);

  void update(Connection connection);

  Optional<VerificationSession> lockVerification(UUID sessionId);

  VerificationSession createVerification(
      UUID connectionId,
      String messageId,
      String linkFingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime createdAt);

  void update(VerificationSession session);

  record Connection(
      UUID id,
      UUID userId,
      String importId,
      ConnectionStatus status,
      OffsetDateTime createdAt,
      OffsetDateTime rotatedAt) {}

  record VerificationSession(
      UUID id,
      UUID connectionId,
      String messageId,
      String linkFingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime consumedAt) {}
}
