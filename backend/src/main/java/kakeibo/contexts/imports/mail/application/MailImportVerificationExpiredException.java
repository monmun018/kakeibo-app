package kakeibo.contexts.imports.mail.application;

/** Signals that an owned verification session is no longer usable. */
public class MailImportVerificationExpiredException extends RuntimeException {
    public MailImportVerificationExpiredException() {
        super("Mail import verification has expired");
    }
}
