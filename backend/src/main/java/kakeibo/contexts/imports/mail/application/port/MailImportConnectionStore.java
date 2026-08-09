package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;

/** Persistence capability required by connection onboarding without exposing JPA types. */
public interface MailImportConnectionStore {
  Optional<Connection> findCurrent(UUID userId);

  Optional<Connection> lockConnection(UUID connectionId);

  Optional<Connection> findConnection(UUID connectionId);

  /** Activates a setup-ready connection exactly once after trusted provider mail is persisted. */
  boolean activateIfSetupReady(UUID connectionId);

  Connection create(UUID userId, String importId, OffsetDateTime createdAt);

  void update(Connection connection);

  Optional<VerificationSession> lockVerification(UUID sessionId);

  Optional<VerificationSession> findVerification(UUID sessionId);

  VerificationSession createVerification(
      UUID connectionId,
      String messageId,
      OffsetDateTime messageInternalDate,
      String linkFingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime createdAt);

  /**
   * Records verified Gmail evidence and advances the same current connection to ready in one short
   * transaction.
   */
  Optional<VerificationSession> recordVerificationIfCurrent(
      Connection expectedConnection,
      String messageId,
      OffsetDateTime messageInternalDate,
      String linkFingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime createdAt);

  void update(VerificationSession session);

  /**
   * Durably records the hash of a newly issued redirect capability for an owned session.
   *
   * @return {@code true} only when the session is still usable by the owner
   */
  boolean issueRedirectNonce(
      UUID userId, UUID sessionId, String nonceHash, OffsetDateTime expiresAt, OffsetDateTime now);

  /** Atomically consumes an unexpired redirect capability and returns its redacted evidence. */
  Optional<VerificationSession> consumeRedirectNonce(
      UUID userId, String nonceHash, OffsetDateTime now);

  /** Atomically claims a legacy verification redirect before its Gmail evidence is re-fetched. */
  Optional<VerificationSession> consumeVerificationRedirect(
      UUID userId, UUID sessionId, OffsetDateTime now);

  /**
   * Marks a successfully revalidated redirect as opened in a short transaction.
   *
   * @return the locked connection only if its lifecycle still permits the transition
   */
  Optional<Connection> transitionConsumedRedirect(UUID userId, UUID sessionId, OffsetDateTime now);

  record Connection(
      UUID id,
      UUID userId,
      String importId,
      ConnectionStatus status,
      OffsetDateTime createdAt,
      OffsetDateTime rotatedAt) {}

  /**
   * Redacted, durable tuple that identifies the verified Gmail message without retaining content.
   */
  record VerificationSession(
      UUID id,
      UUID connectionId,
      String messageId,
      OffsetDateTime messageInternalDate,
      String linkFingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime consumedAt) {}
}
