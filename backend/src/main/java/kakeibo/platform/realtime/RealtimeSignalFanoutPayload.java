package kakeibo.platform.realtime;

/**
 * Internal fanout message serialized across RabbitMQ so every backend replica delivers thin
 * signals to matching in-memory SSE sessions.
 *
 * @param userId canonical authenticated owner identifier
 * @param signal thin signal envelope
 */
public record RealtimeSignalFanoutPayload(String userId, RealtimeSignal signal) {}
