package kakeibo.contexts.identity.reauth.application;

/** Raised when step-up password or one-time email verification fails or the challenge expired. */
public class InvalidReauthCredentialException extends RuntimeException {

    private final String errorCode;

    /** Creates an exception carrying a stable public error code. */
    public InvalidReauthCredentialException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
