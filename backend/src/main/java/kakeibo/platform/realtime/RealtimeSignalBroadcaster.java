package kakeibo.platform.realtime;

/**
 * Cross-instance fanout transport abstraction responsible for distributing serialized thin realtime
 * signals to every backend replica holding active SSE connections for a user.
 */
public interface RealtimeSignalBroadcaster {

    /**
     * Broadcasts a thin realtime signal for {@code userId} across all subscribed backend instances.
     *
     * @param userId canonical authenticated owner identifier
     * @param signal validated thin signal envelope
     */
    void broadcast(String userId, RealtimeSignal signal);
}
