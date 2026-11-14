package kakeibo.contexts.imports.mail.application;

/** Signals that the caller's connection cannot yet perform the requested onboarding action. */
public class MailImportConnectionNotReadyException extends RuntimeException {
    public MailImportConnectionNotReadyException() {
        super("Mail import connection is not ready");
    }
}
