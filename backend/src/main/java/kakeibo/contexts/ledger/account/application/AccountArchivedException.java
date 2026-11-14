package kakeibo.contexts.ledger.account.application;

/** Signals that a write mutation cannot be performed on an archived account. */
public final class AccountArchivedException extends RuntimeException {

    /** Creates the domain failure indicating that the target account is archived. */
    public AccountArchivedException() {
        super("Account is archived");
    }

    /**
     * Creates the domain failure with a specific explanatory message.
     *
     * @param message descriptive failure explanation
     */
    public AccountArchivedException(String message) {
        super(message);
    }

    /**
     * Creates the domain failure indicating that the target account is archived.
     *
     * @param accountId the identifier of the archived account
     */
    public AccountArchivedException(java.util.UUID accountId) {
        super("Account " + accountId + " is archived and cannot be modified");
    }
}
