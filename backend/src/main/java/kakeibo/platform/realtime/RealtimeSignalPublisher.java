package kakeibo.platform.realtime;

import java.util.UUID;

/**
 * Port for publishing thin realtime signals from application services and context adapters after
 * surrounding database work has committed.
 */
public interface RealtimeSignalPublisher {

    /**
     * Dispatches a thin realtime signal immediately on a best-effort basis without failing the
     * caller if the realtime transport is unavailable.
     *
     * @param userId canonical authenticated owner identifier
     * @param signal thin signal payload to deliver
     */
    void publish(String userId, RealtimeSignal signal);

    /**
     * Dispatches a thin realtime signal immediately for the given owner UUID.
     *
     * @param userId authenticated owner UUID
     * @param signal thin signal payload to deliver
     */
    default void publish(UUID userId, RealtimeSignal signal) {
        if (userId != null) {
            publish(userId.toString(), signal);
        }
    }

    /**
     * Defers publication until the active Spring transaction commits, suppressing emission if the
     * transaction rolls back; executes immediately when no transaction synchronization is active.
     *
     * @param userId canonical authenticated owner identifier
     * @param signal thin signal payload to deliver after commit
     */
    void publishAfterCommit(String userId, RealtimeSignal signal);

    /**
     * Defers publication for the given owner UUID until transaction commit.
     *
     * @param userId authenticated owner UUID
     * @param signal thin signal payload to deliver after commit
     */
    default void publishAfterCommit(UUID userId, RealtimeSignal signal) {
        if (userId != null) {
            publishAfterCommit(userId.toString(), signal);
        }
    }
}
