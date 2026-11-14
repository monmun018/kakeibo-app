package kakeibo.contexts.identity.auth.application;

/** Stable public failure that hides Google token verification details. */
public class AuthGoogleFailedException extends RuntimeException {

    /** Creates the stable Google authentication failure without exposing verification details. */
    public AuthGoogleFailedException() {
        super("Google authentication failed");
    }
}
