package kakeibo.platform.realtime;

/**
 * Serialized outbound SSE frame queued on the shared realtime hub for a specific user session.
 *
 * <p>Setting {@code sseCursorId} updates the browser {@code EventSource.lastEventId} cursor; leaving
 * it {@code null} delivers non-cursor signals without overwriting another replay stream's cursor.
 *
 * @param userId canonical authenticated owner identifier
 * @param eventType SSE {@code event:} name dispatched to browser listeners
 * @param sseCursorId nullable SSE {@code id:} cursor header value
 * @param dataJson serialized JSON payload delivered in the SSE {@code data:} field
 */
public record RealtimeFrame(
        String userId, String eventType, String sseCursorId, String dataJson) {

    /** Validates required routing and payload invariants before queueing for delivery. */
    public RealtimeFrame {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("Realtime frame userId must not be blank");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("Realtime frame eventType must not be blank");
        }
        if (dataJson == null) {
            throw new IllegalArgumentException("Realtime frame dataJson must not be null");
        }
    }
}
