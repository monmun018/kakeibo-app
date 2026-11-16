package kakeibo.platform.realtime;

import java.util.UUID;

/**
 * Cross-instance fanout transport abstraction responsible for distributing serialized thin realtime
 * signals and session control notifications to every backend replica holding active SSE connections.
 */
public interface RealtimeSignalBroadcaster {

    /**
     * Broadcasts a thin realtime signal for {@code userId} across all subscribed backend instances.
     *
     * @param userId canonical authenticated owner identifier
     * @param signal validated thin signal envelope
     */
    void broadcast(String userId, RealtimeSignal signal);

    /**
     * Broadcasts an internal session-revocation notice so every backend replica immediately closes
     * matching open SSE streams without exposing an event frame to clients.
     *
     * @param userId canonical authenticated owner identifier
     * @param sessionId specific revoked session family ID, or {@code null} to evict inactive ones
     */
    default void broadcastSessionRevocation(String userId, UUID sessionId) {}
}
