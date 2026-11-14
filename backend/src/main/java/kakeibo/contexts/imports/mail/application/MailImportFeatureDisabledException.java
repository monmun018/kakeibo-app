package kakeibo.contexts.imports.mail.application;

/** Signals the opt-in Mail Import feature is disabled. */
public class MailImportFeatureDisabledException extends RuntimeException {
    public MailImportFeatureDisabledException() {
        super("Mail import is disabled");
    }
}
