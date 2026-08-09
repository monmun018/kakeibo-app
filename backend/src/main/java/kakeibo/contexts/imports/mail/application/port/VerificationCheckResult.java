package kakeibo.contexts.imports.mail.application.port;

import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;

/** Result of searching for an eligible forwarding-verification message. */
public record VerificationCheckResult(UUID sessionId, ConnectionStatus status, boolean found) {}
