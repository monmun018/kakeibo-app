package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;

/** Signals a retryable failure while communicating with the configured mailbox. */
public class EmailInboxUnavailableException extends RuntimeException {
    private final OffsetDateTime retryAfter;

    /** Creates a redacted retryable mailbox failure without exposing provider response details. */
    public EmailInboxUnavailableException(Throwable cause) {
        this(cause, null);
    }

    /**
     * Creates a redacted retryable mailbox failure carrying an optional provider-supplied retry
     * timestamp (for example from a {@code Retry-After} header or quota error payload).
     *
     * @param cause underlying transport or API exception
     * @param retryAfter earliest instant the provider indicated a retry may succeed, or {@code null}
     */
    public EmailInboxUnavailableException(Throwable cause, OffsetDateTime retryAfter) {
        super("Mailbox is temporarily unavailable", cause);
        this.retryAfter = retryAfter;
    }

    /** Returns the provider-advised earliest retry time when present. */
    public Optional<OffsetDateTime> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
