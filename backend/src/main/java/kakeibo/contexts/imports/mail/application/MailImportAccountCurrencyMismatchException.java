package kakeibo.contexts.imports.mail.application;

/** Signals that the selected account cannot hold the JPY-only Mail Import transaction. */
public class MailImportAccountCurrencyMismatchException extends RuntimeException {
    public MailImportAccountCurrencyMismatchException(Throwable cause) {
        super("MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH", cause);
    }
}
