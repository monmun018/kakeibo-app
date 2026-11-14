package kakeibo.contexts.ledger.account.domain;

/** Signals that an account's currency cannot be modified once transactions have been recorded. */
public final class AccountCurrencyCannotChangeException extends RuntimeException {

    /**
     * Creates the domain failure indicating that account currency is immutable after transactions
     * exist.
     */
    public AccountCurrencyCannotChangeException() {
        super("Wallet currency cannot change after transactions exist");
    }
}
