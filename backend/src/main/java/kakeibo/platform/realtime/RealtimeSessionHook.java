package kakeibo.platform.realtime;

/**
 * Lifecycle hook returned by a {@link RealtimeSessionCustomizer} when attaching an adapter session
 * to a shared SSE connection.
 */
public interface RealtimeSessionHook extends AutoCloseable {

    /**
     * Reports whether this adapter already emitted an initial control frame (such as {@code
     * stream.init} or {@code stream.reset}) during connect replay.
     *
     * @return {@code true} if an initial handshake or reset frame was queued
     */
    default boolean emittedInitialControlFrame() {
        return false;
    }

    /** Releases adapter-specific per-subscriber state when the SSE connection terminates. */
    @Override
    default void close() {}
}
