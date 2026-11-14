package kakeibo.contexts.imports.mail.application.port;

import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;

/** Read-model projection of a user's forwarding connection. */
public record ConnectionView(
        UUID connectionId, String forwardingAddress, ConnectionStatus status, UUID defaultAccountId) {

    /** Preserves the legacy connection view shape when no default account is configured. */
    public ConnectionView(UUID connectionId, String forwardingAddress, ConnectionStatus status) {
        this(connectionId, forwardingAddress, status, null);
    }
}
