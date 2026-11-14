package kakeibo.contexts.identity.auth.application;

import java.util.Objects;

/** Stable refresh-grant failure carrying the wire error code used by API handlers. */
public final class RefreshGrantException extends RuntimeException {

    private final Code code;

    /** Creates a refresh failure whose code is safe to expose through the API contract. */
    public RefreshGrantException(Code code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code, "Refresh grant code is required");
    }

    public Code code() {
        return code;
    }

    /** Stable refresh failure codes exposed through API error contracts. */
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
