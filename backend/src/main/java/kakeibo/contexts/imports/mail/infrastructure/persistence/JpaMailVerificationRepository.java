package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailConnectionRepository;
import kakeibo.contexts.imports.mail.application.MailVerificationRepository;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** JPA adapter for redacted verification evidence and one-time redirect capabilities. */
@Component
public class JpaMailVerificationRepository implements MailVerificationRepository {
    private final MailConnectionJpaRepository connections;
    private final MailVerificationSessionJpaRepository sessions;
    private final TransactionTemplate requiresNew;

    /** Creates the verification adapter with independent short transaction support. */
    public JpaMailVerificationRepository(
            MailConnectionJpaRepository connections,
            MailVerificationSessionJpaRepository sessions,
            PlatformTransactionManager transactionManager) {
        this.connections = connections;
        this.sessions = sessions;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Optional<VerificationSession> findVerification(UUID id) {
        return sessions.findById(id).map(this::session);
    }

    @Override
    public Optional<VerificationSession> recordVerificationIfCurrent(
            MailConnectionRepository.Connection expectedConnection,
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
                                    || ConnectionStatus.VERIFICATION_READY.name().equals(connection.getStatus()))) {
                        return Optional.empty();
                    }
                    MailImportVerificationSessionEntity session = new MailImportVerificationSessionEntity();
                    session.setId(UuidGenerator.nextUuid());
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

    @Override
    public boolean issueRedirectNonce(
            UUID userId, UUID sessionId, String nonceHash, OffsetDateTime expiresAt, OffsetDateTime now) {
        return Boolean.TRUE.equals(
                requiresNew.execute(
                        ignored ->
                                sessions.issueRedirectNonce(userId, sessionId, nonceHash, expiresAt, now) == 1));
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
    public Optional<MailConnectionRepository.Connection> transitionConsumedRedirect(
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

    /** Maps the cross-table lifecycle result without exposing its JPA entity. */
    private MailConnectionRepository.Connection connection(MailImportConnectionEntity entity) {
        return new MailConnectionRepository.Connection(
                entity.getId(),
                entity.getUserId(),
                entity.getImportId(),
                ConnectionStatus.valueOf(entity.getStatus()),
                entity.getCreatedAt(),
                entity.getRotatedAt(),
                entity.getDefaultAccountId());
    }

    /** Maps persisted verification evidence to the redacted application record. */
    private VerificationSession session(MailImportVerificationSessionEntity entity) {
        return new VerificationSession(
                entity.getId(),
                entity.getConnectionId(),
                entity.getMessageId(),
                entity.getMessageInternalDate(),
                entity.getLinkFingerprint(),
                entity.getExpiresAt(),
                entity.getConsumedAt());
    }
}
