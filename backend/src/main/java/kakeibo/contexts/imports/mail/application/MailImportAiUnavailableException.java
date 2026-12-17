package kakeibo.contexts.imports.mail.application;

/** Signals that on-demand AI category suggestion is disabled, unconfigured, or unavailable. */
public final class MailImportAiUnavailableException extends RuntimeException {
    /** Creates an AI availability exception with an operator-safe summary message. */
    public MailImportAiUnavailableException(String message) {
        super(message);
    }

    /** Creates an AI availability exception wrapping an underlying transport failure. */
    public MailImportAiUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
