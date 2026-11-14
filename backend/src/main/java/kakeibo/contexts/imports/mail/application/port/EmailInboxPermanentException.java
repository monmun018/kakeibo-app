package kakeibo.contexts.imports.mail.application.port;

/**
 * Signals that the configured mailbox rejected a request and retrying the run cannot recover it.
 */
public class EmailInboxPermanentException extends RuntimeException {
    /** Creates a redacted terminal mailbox failure without exposing provider response details. */
    public EmailInboxPermanentException(Throwable cause) {
        super("Mailbox request was rejected", cause);
    }
}
