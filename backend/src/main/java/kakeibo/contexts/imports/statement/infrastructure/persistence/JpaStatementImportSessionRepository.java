package kakeibo.contexts.imports.statement.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** Implements the Statement Import session repository using JPA and the existing schema. */
@Component
public final class JpaStatementImportSessionRepository implements StatementImportSessionRepository {
    private final TransactionImportSessionJpaRepository sessions;
    private final StatementImportMapper mapper;

    /** Creates the session repository over Spring Data and the persistence mapper. */
    public JpaStatementImportSessionRepository(
            TransactionImportSessionJpaRepository sessions, StatementImportMapper mapper) {
        this.sessions = sessions;
        this.mapper = mapper;
    }

    /** {@inheritDoc} */
    @Override
    public StoredSession save(NewSession session) {
        return mapper.toStoredSession(sessions.save(mapper.newEntity(session)));
    }

    /** {@inheritDoc} */
    @Override
    public Optional<StoredSession> findActive(UUID sessionId, UUID userId, OffsetDateTime now) {
        return sessions
                .findByIdAndUserIdAndExpiresAtAfter(sessionId, userId, now)
                .map(mapper::toStoredSession);
    }

    /** {@inheritDoc} */
    @Override
    public void assignAccount(UUID sessionId, UUID userId, UUID accountId) {
        TransactionImportSessionEntity session =
                sessions
                        .findByIdAndUserId(sessionId, userId)
                        .orElseThrow(() -> new NotFoundException("Preview not found or expired"));
        session.setAccountId(accountId);
        sessions.save(session);
    }

    /** {@inheritDoc} */
    @Override
    public SessionPage findHistory(UUID userId, int page, int size) {
        Page<TransactionImportSessionEntity> result =
                sessions.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
        return new SessionPage(
                result.getContent().stream().map(mapper::toStoredSession).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements());
    }

    /** {@inheritDoc} */
    @Override
    public Optional<StoredSession> findById(UUID sessionId, UUID userId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(mapper::toStoredSession);
    }
}
