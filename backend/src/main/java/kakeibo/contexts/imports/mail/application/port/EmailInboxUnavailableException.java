package kakeibo.contexts.imports.mail.application.port;

/** Signals a retryable failure while communicating with the configured mailbox. */
public class EmailInboxUnavailableException extends RuntimeException {
  /** Creates a redacted retryable mailbox failure without exposing provider response details. */
  public EmailInboxUnavailableException(Throwable cause) {
    super("Mailbox is temporarily unavailable", cause);
  }
}
