package kakeibo.contexts.imports.mail.infrastructure.gmail;

/** Signals a non-retryable Gmail request rejection. */
public class GmailPermanentException extends RuntimeException {

    /** Creates a redacted terminal Gmail failure. */
    public GmailPermanentException(Throwable cause) {
        super("Gmail request was rejected", cause);
    }
}
