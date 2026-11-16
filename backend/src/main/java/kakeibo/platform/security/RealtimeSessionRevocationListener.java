package kakeibo.platform.security;

import java.util.Objects;
import kakeibo.platform.realtime.RealtimeSignalBroadcaster;
import kakeibo.platform.realtime.RealtimeStreamHub;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Evicts local SSE subscriptions on committed {@link SessionRevokedEvent}s before broadcasting
 * the revocation to the other backend replicas via {@link RealtimeSignalBroadcaster}.
 */
@Component
public class RealtimeSessionRevocationListener {

    private static final Logger log =
            LoggerFactory.getLogger(RealtimeSessionRevocationListener.class);

    private final RealtimeSignalBroadcaster broadcaster;
    private final RealtimeStreamHub streamHub;

    /**
     * Constructs the revocation listener wiring local SSE eviction and cross-replica broadcast.
     *
     * @param broadcaster cross-replica fanout broadcaster
     * @param streamHub local SSE transport hub
     */
    public RealtimeSessionRevocationListener(
            RealtimeSignalBroadcaster broadcaster, RealtimeStreamHub streamHub) {
        this.broadcaster = Objects.requireNonNull(broadcaster, "broadcaster must not be null");
        this.streamHub = Objects.requireNonNull(streamHub, "streamHub must not be null");
    }

    /** Evicts matching SSE streams across replicas immediately after revocation commits. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSessionRevoked(SessionRevokedEvent event) {
        if (event == null || event.userId() == null) {
            return;
        }
        String userId = event.userId().toString();
        streamHub.evictRevokedSubscriptions(userId, event.familyId());
        try {
            broadcaster.broadcastSessionRevocation(userId, event.familyId());
        } catch (Exception ex) {
            log.warn(
                    "Cross-replica session revocation broadcast failed for userId={}: {}",
                    userId,
                    ex.getMessage());
        }
    }
}
