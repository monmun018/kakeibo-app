package kakeibo.platform.realtime;

import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Default {@link RealtimeSignalPublisher} enforcing transactional after-commit isolation and
 * best-effort delivery so transport errors never roll back or break committed domain writes.
 */
@Service
public class DefaultRealtimeSignalPublisher implements RealtimeSignalPublisher {

    private static final Logger log = LoggerFactory.getLogger(DefaultRealtimeSignalPublisher.class);

    private final RealtimeSignalBroadcaster broadcaster;
    private final RealtimeStreamHub streamHub;

    /**
     * Constructs the publisher with the fanout broadcaster and local hub fallback.
     *
     * @param broadcaster distributed or local broadcaster used on normal dispatch
     * @param streamHub local SSE hub fallback when remote fanout encounters transient failure
     */
    public DefaultRealtimeSignalPublisher(
            RealtimeSignalBroadcaster broadcaster, RealtimeStreamHub streamHub) {
        this.broadcaster = Objects.requireNonNull(broadcaster, "broadcaster must not be null");
        this.streamHub = Objects.requireNonNull(streamHub, "streamHub must not be null");
    }

    /** {@inheritDoc} */
    @Override
    public void publish(String userId, RealtimeSignal signal) {
        if (userId == null || userId.isBlank() || signal == null) {
            return;
        }
        // Step 1: Dispatch through the active fanout broadcaster without propagating transport errors
        try {
            broadcaster.broadcast(userId, signal);
        } catch (Exception ex) {
            log.warn(
                    "Realtime broadcast failed for type={} userId={}, falling back locally: {}",
                    signal.type(),
                    userId,
                    ex.getMessage());
            // Step 2: Best-effort local delivery so same-instance open tabs still observe the change
            try {
                streamHub.deliverSignalLocal(userId, signal);
            } catch (Exception localEx) {
                log.warn(
                        "Local realtime fallback failed for type={} userId={}: {}",
                        signal.type(),
                        userId,
                        localEx.getMessage());
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public void publishAfterCommit(String userId, RealtimeSignal signal) {
        if (userId == null || userId.isBlank() || signal == null) {
            return;
        }
        // Step 1: Register an after-commit hook when executing inside an active transaction
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            publish(userId, signal);
                        }
                    });
            return;
        }
        // Step 2: Outside a transaction, dispatch immediately
        publish(userId, signal);
    }
}
