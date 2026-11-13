package kakeibo.api.error;

/** Signals that an API feature or endpoint is temporarily disabled at runtime. */
public class FeatureTemporarilyDisabledException extends RuntimeException {

    /** Creates the exception with a caller-facing reason message. */
    public FeatureTemporarilyDisabledException(String message) {
        super(message);
    }
}
