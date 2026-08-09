package kakeibo.contexts.imports.mail.infrastructure.persistence;

import com.github.f4b6a3.uuid.UuidCreator;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.MailImportConnectionStore;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** JPA adapter for the redacted connection and verification persistence boundary. */
@Component
public class JpaMailImportConnectionStore implements MailImportConnectionStore {
  private final MailImportConnectionRepository connections;
  private final MailImportVerificationSessionRepository sessions;
  private final TransactionTemplate requiresNew;

  public JpaMailImportConnectionStore(
      MailImportConnectionRepository connections,
      MailImportVerificationSessionRepository sessions,
      PlatformTransactionManager transactionManager) {
    this.connections = connections;
    this.sessions = sessions;
    this.requiresNew = new TransactionTemplate(transactionManager);
    this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public Optional<Connection> findCurrent(UUID userId) {
    return connections
        .findFirstByUserIdAndStatusNotIn(userId, List.of("DISABLED", "ROTATED"))
        .map(this::connection);
  }

  public Optional<Connection> lockConnection(UUID id) {
    return connections.findLockedById(id).map(this::connection);
  }

  @Override
  public Optional<Connection> findConnection(UUID id) {
    return connections.findById(id).map(this::connection);
  }

  @Override
  public boolean activateIfSetupReady(UUID connectionId) {
    return requiresNew.execute(
        ignored -> connections.activateIfSetupReady(connectionId) == 1);
  }

  public Connection create(UUID userId, String importId, OffsetDateTime createdAt) {
    MailImportConnectionEntity e = new MailImportConnectionEntity();
    e.setId(UuidCreator.getTimeOrderedEpoch());
    e.setUserId(userId);
    e.setImportId(importId);
    e.setStatus(ConnectionStatus.ADDRESS_ISSUED.name());
    e.setCreatedAt(createdAt);
    return connection(connections.save(e));
  }

  public void update(Connection c) {
    MailImportConnectionEntity e = connections.findLockedById(c.id()).orElseThrow();
    e.setStatus(c.status().name());
    e.setRotatedAt(c.rotatedAt());
    connections.save(e);
  }

  public Optional<VerificationSession> lockVerification(UUID id) {
    return sessions.findLockedById(id).map(this::session);
  }

  @Override
  public Optional<VerificationSession> findVerification(UUID id) {
    return sessions.findById(id).map(this::session);
  }

  public VerificationSession createVerification(
      UUID connectionId,
      String messageId,
      OffsetDateTime messageInternalDate,
      String fingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime createdAt) {
    MailImportVerificationSessionEntity e = new MailImportVerificationSessionEntity();
    e.setId(UuidCreator.getTimeOrderedEpoch());
    e.setConnectionId(connectionId);
    e.setMessageId(messageId);
    e.setMessageInternalDate(messageInternalDate);
    e.setLinkFingerprint(fingerprint);
    e.setExpiresAt(expiresAt);
    e.setCreatedAt(createdAt);
    return session(sessions.save(e));
  }

  @Override
  public Optional<VerificationSession> recordVerificationIfCurrent(
      Connection expectedConnection,
      String messageId,
      OffsetDateTime messageInternalDate,
      String fingerprint,
      OffsetDateTime expiresAt,
      OffsetDateTime createdAt) {
    return requiresNew.execute(
        ignored -> {
          var connection = connections.findLockedById(expectedConnection.id()).orElse(null);
          if (connection == null
              || !connection.getUserId().equals(expectedConnection.userId())
              || !connection.getImportId().equals(expectedConnection.importId())
              || !(ConnectionStatus.ADDRESS_ISSUED.name().equals(connection.getStatus())
                  || ConnectionStatus.VERIFICATION_READY.name().equals(connection.getStatus())))
            return Optional.empty();
          MailImportVerificationSessionEntity session = new MailImportVerificationSessionEntity();
          session.setId(UuidCreator.getTimeOrderedEpoch());
          session.setConnectionId(connection.getId());
          session.setMessageId(messageId);
          session.setMessageInternalDate(messageInternalDate);
          session.setLinkFingerprint(fingerprint);
          session.setExpiresAt(expiresAt);
          session.setCreatedAt(createdAt);
          connection.setStatus(ConnectionStatus.VERIFICATION_READY.name());
          connections.save(connection);
          return Optional.of(session(sessions.save(session)));
        });
  }

  public void update(VerificationSession s) {
    MailImportVerificationSessionEntity e = sessions.findLockedById(s.id()).orElseThrow();
    e.setConsumedAt(s.consumedAt());
    sessions.save(e);
  }

  @Override
  public boolean issueRedirectNonce(
      UUID userId, UUID sessionId, String nonceHash, OffsetDateTime expiresAt, OffsetDateTime now) {
    return sessions.issueRedirectNonce(userId, sessionId, nonceHash, expiresAt, now) == 1;
  }

  @Override
  public Optional<VerificationSession> consumeRedirectNonce(
      UUID userId, String nonceHash, OffsetDateTime now) {
    return requiresNew.execute(
        ignored -> {
          if (sessions.consumeRedirectNonce(userId, nonceHash, now) != 1) return Optional.empty();
          return sessions.findByRedirectNonceHash(nonceHash).map(this::session);
        });
  }

  @Override
  public Optional<VerificationSession> consumeVerificationRedirect(
      UUID userId, UUID sessionId, OffsetDateTime now) {
    return requiresNew.execute(
        ignored -> {
          if (sessions.consumeVerificationRedirect(userId, sessionId, now) != 1)
            return Optional.empty();
          return sessions.findById(sessionId).map(this::session);
        });
  }

  @Override
  public Optional<Connection> transitionConsumedRedirect(
      UUID userId, UUID sessionId, OffsetDateTime now) {
    return requiresNew.execute(
        ignored -> {
          var session = sessions.findLockedById(sessionId).orElse(null);
          if (session == null
              || (session.getConsumedAt() == null && session.getRedirectNonceConsumedAt() == null))
            return Optional.empty();
          var connection = connections.findLockedById(session.getConnectionId()).orElse(null);
          if (connection == null
              || !connection.getUserId().equals(userId)
              || !ConnectionStatus.VERIFICATION_READY.name().equals(connection.getStatus()))
            return Optional.empty();
          connection.setStatus(ConnectionStatus.VERIFICATION_OPENED.name());
          connections.save(connection);
          return Optional.of(connection(connection));
        });
  }

  private Connection connection(MailImportConnectionEntity e) {
    return new Connection(
        e.getId(),
        e.getUserId(),
        e.getImportId(),
        ConnectionStatus.valueOf(e.getStatus()),
        e.getCreatedAt(),
        e.getRotatedAt());
  }

  private VerificationSession session(MailImportVerificationSessionEntity e) {
    return new VerificationSession(
        e.getId(),
        e.getConnectionId(),
        e.getMessageId(),
        e.getMessageInternalDate(),
        e.getLinkFingerprint(),
        e.getExpiresAt(),
        e.getConsumedAt());
  }
}
