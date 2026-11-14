package kakeibo.contexts.notifications.application;

import java.util.Objects;
import kakeibo.platform.realtime.RealtimeSignal;
import kakeibo.platform.realtime.RealtimeSignalPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Notifications bounded-context adapter bridging committed inbox state changes onto the shared
 * {@link RealtimeSignalPublisher} as cursor-neutral {@code notification.changed} thin signals.
 */
@Component
public class NotificationRealtimeAdapter {

    /** Canonical SSE signal name emitted when a user's durable notification inbox changes. */
    public static final String SIGNAL_TYPE_CHANGED = "notification.changed";

    private final RealtimeSignalPublisher signalPublisher;

    /**
     * Constructs the adapter backed by the shared platform signal publisher.
     *
     * @param signalPublisher platform realtime signal publisher
     */
    public NotificationRealtimeAdapter(RealtimeSignalPublisher signalPublisher) {
        this.signalPublisher =
                Objects.requireNonNull(signalPublisher, "signalPublisher must not be null");
    }

    /**
     * Emits {@code notification.changed} on {@link TransactionPhase#AFTER_COMMIT} when an active
     * database transaction exists so browser tabs never observe pre-commit races or rolled-back
     * mutations, falling back to immediate execution ({@code fallbackExecution = true}) only when
     * invoked outside a transaction boundary.
     *
     * @param event inbox change event raised by notification command or projection services
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onInboxChanged(NotificationInboxChangedEvent event) {
        if (event == null || event.userId() == null) {
            return;
        }
        RealtimeSignal signal =
                RealtimeSignal.thin(
                        SIGNAL_TYPE_CHANGED,
                        event.resourceId(),
                        event.eventId(),
                        event.occurredAt());
        signalPublisher.publish(event.userId(), signal);
    }
}
