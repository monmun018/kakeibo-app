package kakeibo.contexts.imports.mail.application;

/** Signals that an owned verification session cannot be found. */
public class MailImportVerificationNotFoundException extends RuntimeException {
    public MailImportVerificationNotFoundException() {
        super("Mail import verification was not found");
    }
}
