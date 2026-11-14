package kakeibo.contexts.imports.mail.infrastructure.gmail;

/** Signals a retryable failure while communicating with Gmail. */
public class GmailUnavailableException extends RuntimeException {

    /** Creates a redacted retryable Gmail failure. */
    public GmailUnavailableException(Throwable cause) {
        super("Gmail is temporarily unavailable", cause);
    }
}
