package kakeibo.platform.realtime;

/**
 * Extension point allowing bounded contexts with durable cursors or session state to participate in
 * the shared {@code GET /events} SSE handshake without adding domain logic to the core hub.
 */
public interface RealtimeSessionCustomizer {

    /**
     * Returns a stable identifier for diagnostics and logging.
     *
     * @return unique adapter identifier
     */
    String adapterId();

    /**
     * Attaches adapter-specific session state and enqueues any missed replay frames for a newly
     * opened SSE connection.
     *
     * @param handle shared transport handle used to enqueue replay and live frames
     * @param userId canonical authenticated owner identifier
     * @param lastEventId raw {@code Last-Event-ID} cursor supplied by the client, or {@code null}
     * @return cleanup hook registered with the transport session, or {@code null} if stateless
     */
    RealtimeSessionHook openSession(
            RealtimeSubscriptionHandle handle, String userId, String lastEventId);
}
