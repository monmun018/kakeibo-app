package kakeibo.contexts.imports.mail.domain.connection;

import java.util.Objects;
import java.util.UUID;

/** Framework-free aggregate that protects the forwarding-connection onboarding lifecycle. */
public final class MailImportConnection {
    private final UUID id;
    private final UUID userId;
    private final String forwardingAddress;
    private ConnectionStatus status;
    private long version;

    private MailImportConnection(UUID id, UUID userId, String forwardingAddress) {
        this.id = Objects.requireNonNull(id, "id is required");
        this.userId = Objects.requireNonNull(userId, "userId is required");
        this.forwardingAddress =
                Objects.requireNonNull(forwardingAddress, "forwardingAddress is required");
        this.status = ConnectionStatus.ADDRESS_ISSUED;
    }

    /** Creates a new connection after its opaque forwarding address has been issued. */
    public static MailImportConnection addressIssued(UUID id, UUID userId, String forwardingAddress) {
        return new MailImportConnection(id, userId, forwardingAddress);
    }

    /** Marks that a valid Gmail verification message was observed. */
    public void markVerificationReady() {
        transition(ConnectionStatus.ADDRESS_ISSUED, ConnectionStatus.VERIFICATION_READY);
    }

    /** Marks that the user explicitly opened the protected verification flow. */
    public void markVerificationOpened() {
        transition(ConnectionStatus.VERIFICATION_READY, ConnectionStatus.VERIFICATION_OPENED);
    }

    /** Marks that the user confirmed their Gmail forwarding filter setup. */
    public void markSetupReady() {
        transition(ConnectionStatus.VERIFICATION_OPENED, ConnectionStatus.SETUP_READY);
    }

    /** Activates a connection only after valid provider mail has been observed. */
    public void activate() {
        transition(ConnectionStatus.SETUP_READY, ConnectionStatus.ACTIVE);
    }

    /** Retires this connection so it can no longer route new mail. */
    public void disable() {
        retire(ConnectionStatus.DISABLED);
    }

    /** Retires this connection because a replacement alias has been issued. */
    public void rotate() {
        retire(ConnectionStatus.ROTATED);
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public String forwardingAddress() {
        return forwardingAddress;
    }

    public ConnectionStatus status() {
        return status;
    }

    public long version() {
        return version;
    }

    /**
     * Advances the connection from {@code expected} to {@code next} and increments its aggregate
     * version.
     *
     * @throws IllegalStateException when the current status does not match {@code expected}
     */
    private void transition(ConnectionStatus expected, ConnectionStatus next) {
        if (status != expected)
            throw new IllegalStateException("Invalid connection transition from " + status);
        status = next;
        version++;
    }

    /**
     * Moves a non-terminal connection to {@code terminal} and increments its aggregate version.
     *
     * @throws IllegalStateException when the connection is already retired
     */
    private void retire(ConnectionStatus terminal) {
        if (status == ConnectionStatus.DISABLED || status == ConnectionStatus.ROTATED) {
            throw new IllegalStateException("Connection is already retired");
        }
        status = terminal;
        version++;
    }
}
