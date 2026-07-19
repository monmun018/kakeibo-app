package com.example.kakeibo.contexts.identity.application;

import java.util.Objects;

public final class RefreshGrantException extends RuntimeException {

    private final Code code;

    public RefreshGrantException(Code code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code, "Refresh grant code is required");
    }

    public Code code() {
        return code;
    }

    public enum Code {
        INVALID_GRANT("invalid_grant"),
        FAMILY_REVOKED("family_revoked"),
        TOKEN_REUSE_DETECTED("token_reuse_detected"),
        SESSION_IDLE_EXPIRED("session_idle_expired"),
        SESSION_ABSOLUTE_EXPIRED("session_absolute_expired"),
        IDEMPOTENCY_REPLAY_EXPIRED("idempotency_replay_expired"),
        ROTATION_CONFLICT("rotation_conflict");

        private final String wireCode;

        Code(String wireCode) {
            this.wireCode = wireCode;
        }

        public String wireCode() {
            return wireCode;
        }
    }
}
