package kakeibo.contexts.identity.auth.application;

/** Authentication throttle failure carrying the minimum retry delay. */
public class AuthRateLimitedException extends RuntimeException {

    private final long retryAfterSeconds;

    /** Creates a throttle failure with the positive minimum delay before retry. */
    public AuthRateLimitedException(long retryAfterSeconds) {
        super("Too many authentication attempts");
        if (retryAfterSeconds < 1) {
            throw new IllegalArgumentException("retryAfterSeconds must be positive");
        }
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
