package kakeibo.platform.realtime;

/**
 * Fallback in-memory broadcaster used when RabbitMQ multi-replica fanout is disabled or
 * unavailable in focused test slices.
 */
public class LocalRealtimeSignalBroadcaster implements RealtimeSignalBroadcaster {

    private final RealtimeStreamHub streamHub;

    /**
     * Creates a local broadcaster writing signals directly to the local {@link RealtimeStreamHub}.
     *
     * @param streamHub local SSE hub instance
     */
    public LocalRealtimeSignalBroadcaster(RealtimeStreamHub streamHub) {
        this.streamHub = streamHub;
    }

    /** {@inheritDoc} */
    @Override
    public void broadcast(String userId, RealtimeSignal signal) {
        streamHub.deliverSignalLocal(userId, signal);
    }
}
