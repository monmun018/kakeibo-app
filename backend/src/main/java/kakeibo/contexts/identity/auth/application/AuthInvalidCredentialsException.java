package kakeibo.contexts.identity.auth.application;

/** Enumeration-safe failure shared by unknown-email and wrong-password login attempts. */
public class AuthInvalidCredentialsException extends RuntimeException {

    /** Creates the enumeration-safe login failure shared by all credential mismatches. */
    public AuthInvalidCredentialsException() {
        super("Authentication failed");
    }
}
