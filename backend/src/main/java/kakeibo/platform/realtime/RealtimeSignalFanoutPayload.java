package kakeibo.platform.realtime;

import java.util.UUID;

/**
 * Internal fanout message serialized across RabbitMQ so every backend replica delivers thin
 * signals or session eviction control messages to matching in-memory SSE sessions.
 *
 * @param userId canonical authenticated owner identifier
 * @param signal thin signal envelope ({@code null} for control-only fanout frames)
 * @param controlType optional internal control type (e.g. {@link #CONTROL_SESSION_REVOKED})
 * @param sessionId optional target session family identifier for session control messages
 */
public record RealtimeSignalFanoutPayload(
        String userId, RealtimeSignal signal, String controlType, UUID sessionId) {

    /** Control message type instructing all replicas to evict revoked SSE subscriptions. */
    public static final String CONTROL_SESSION_REVOKED = "session.revoked";

    /** Backward-compatible constructor for normal realtime signal fanout payloads. */
    public RealtimeSignalFanoutPayload(String userId, RealtimeSignal signal) {
        this(userId, signal, null, null);
    }

    /** Creates an internal session-revocation control fanout payload. */
    public static RealtimeSignalFanoutPayload sessionRevoked(String userId, UUID sessionId) {
        return new RealtimeSignalFanoutPayload(userId, null, CONTROL_SESSION_REVOKED, sessionId);
    }
}
