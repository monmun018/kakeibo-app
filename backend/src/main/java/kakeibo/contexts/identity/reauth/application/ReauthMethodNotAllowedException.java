package kakeibo.contexts.identity.reauth.application;

/** Raised when the requested step-up method does not match the account's credential configuration. */
public class ReauthMethodNotAllowedException extends RuntimeException {

    /** Creates a method-not-allowed error without revealing credential secrets. */
    public ReauthMethodNotAllowedException(String message) {
        super(message);
    }
}
