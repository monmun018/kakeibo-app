package kakeibo.contexts.identity.auth.application;

/** Stable public failure for registration attempts using an existing email address. */
public class AuthEmailAlreadyRegisteredException extends RuntimeException {

    /** Creates the stable duplicate-registration failure without exposing persistence details. */
    public AuthEmailAlreadyRegisteredException() {
        super("Email already registered");
    }
}
