package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;

/** Persistence capability required by connection onboarding without exposing JPA types. */
public interface MailConnectionRepository {
    /** Returns the user's current non-terminal connection, if one exists. */
    Optional<Connection> findCurrent(UUID userId);

    /** Returns a connection by identity for verification and run processing. */
    Optional<Connection> findConnection(UUID connectionId);

    /** Activates a setup-ready connection exactly once after trusted provider mail is persisted. */
    boolean activateIfSetupReady(UUID connectionId);

    /** Creates a newly issued forwarding identity for the user. */
    Connection create(UUID userId, String importId, OffsetDateTime createdAt);

    /** Persists a caller-validated connection lifecycle transition. */
    void update(Connection connection);

    /** Immutable connection state exposed to Mail application workflows. */
    record Connection(
            UUID id,
            UUID userId,
            String importId,
            ConnectionStatus status,
            OffsetDateTime createdAt,
            OffsetDateTime rotatedAt,
            UUID defaultAccountId) {

        /** Preserves the legacy connection snapshot shape when no default account is configured. */
        public Connection(
                UUID id,
                UUID userId,
                String importId,
                ConnectionStatus status,
                OffsetDateTime createdAt,
                OffsetDateTime rotatedAt) {
            this(id, userId, importId, status, createdAt, rotatedAt, null);
        }
    }
}
