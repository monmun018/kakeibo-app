package kakeibo.platform.realtime;

/**
 * Callback handle passed to {@link RealtimeSessionCustomizer} implementations when a user opens an
 * SSE subscription, allowing adapters to enqueue replay and live frames onto the shared transport.
 */
public interface RealtimeSubscriptionHandle {

    /**
     * Returns the canonical authenticated owner identifier for this SSE subscription.
     *
     * @return owner identifier
     */
    String userId();

    /**
     * Enqueues a replay or handshake frame during session initialization.
     *
     * @param frame serialized SSE frame to deliver
     */
    void enqueueReplay(RealtimeFrame frame);

    /**
     * Enqueues a live frame into this subscriber's bounded outbound queue.
     *
     * @param frame serialized SSE frame to deliver
     */
    void enqueueLive(RealtimeFrame frame);

    /**
     * Indicates whether the underlying subscriber session has been closed or evicted.
     *
     * @return {@code true} when closed
     */
    boolean isClosed();
}
