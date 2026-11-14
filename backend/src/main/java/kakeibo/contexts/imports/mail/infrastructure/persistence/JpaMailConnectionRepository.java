package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailConnectionRepository;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** JPA adapter for Mail connection identity and lifecycle persistence. */
@Component
public class JpaMailConnectionRepository implements MailConnectionRepository {
    private final MailConnectionJpaRepository connections;
    private final TransactionTemplate requiresNew;

    /** Creates the connection adapter with independent activation transactions. */
    public JpaMailConnectionRepository(
            MailConnectionJpaRepository connections, PlatformTransactionManager transactionManager) {
        this.connections = connections;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Returns the user's first connection whose lifecycle is neither disabled nor rotated, mapped to
     * the application-owned snapshot.
     */
    @Override
    public Optional<Connection> findCurrent(UUID userId) {
        return connections
                .findFirstByUserIdAndStatusNotIn(userId, List.of("DISABLED", "ROTATED"))
                .map(this::connection);
    }

    @Override
    public Optional<Connection> findConnection(UUID id) {
        return connections.findById(id).map(this::connection);
    }

    @Override
    public boolean activateIfSetupReady(UUID connectionId) {
        return requiresNew.execute(ignored -> connections.activateIfSetupReady(connectionId) == 1);
    }

    /**
     * Persists a new address-issued connection with a time-ordered identifier and returns its
     * persistence-neutral snapshot.
     */
    @Override
    public Connection create(UUID userId, String importId, OffsetDateTime createdAt) {
        MailImportConnectionEntity e = new MailImportConnectionEntity();
        e.setId(UuidGenerator.nextUuid());
        e.setUserId(userId);
        e.setImportId(importId);
        e.setStatus(ConnectionStatus.ADDRESS_ISSUED.name());
        e.setCreatedAt(createdAt);
        return connection(connections.saveAndFlush(e));
    }

    /**
     * Locks the identified connection and persists only its caller-validated lifecycle and rotation
     * timestamp, failing when the row no longer exists.
     */
    @Override
    public void update(Connection c) {
        requiresNew.executeWithoutResult(
                ignored -> {
                    MailImportConnectionEntity e = connections.findLockedById(c.id()).orElseThrow();
                    e.setStatus(c.status().name());
                    e.setRotatedAt(c.rotatedAt());
                    e.setDefaultAccountId(c.defaultAccountId());
                    connections.saveAndFlush(e);
                });
    }

    /** Maps persisted connection state without exposing the JPA entity. */
    private Connection connection(MailImportConnectionEntity e) {
        return new Connection(
                e.getId(),
                e.getUserId(),
                e.getImportId(),
                ConnectionStatus.valueOf(e.getStatus()),
                e.getCreatedAt(),
                e.getRotatedAt(),
                e.getDefaultAccountId());
    }
}
