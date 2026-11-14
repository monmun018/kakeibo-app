package kakeibo.contexts.ledger.account.application;

/** Signals that an account cannot be deleted while active transactions still reference it. */
public final class AccountHasTransactionsException extends RuntimeException {

    /** Creates the domain failure without exposing persistence details to callers. */
    public AccountHasTransactionsException() {
        super("Account has existing transactions");
    }
}
