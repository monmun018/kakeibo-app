package com.example.kakeibo.contexts.identity.application;

public class AuthRateLimitedException extends RuntimeException {

    private final long retryAfterSeconds;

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
