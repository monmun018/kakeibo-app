package kakeibo.platform.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import kakeibo.platform.security.RealtimeSessionRevocationListener;
import kakeibo.platform.security.SessionRevokedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit tests verifying transactional after-commit signal dispatch, rollback suppression, broker
 * error isolation, and multi-replica RabbitMQ fanout propagation across distinct hubs.
 */
class DefaultRealtimeSignalPublisherTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-11-14T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @AfterEach
    void cleanTransactionSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @SuppressWarnings("unchecked")
    private static RealtimeStreamHub createHub() {
        ObjectProvider<RealtimeSessionCustomizer> empty = mock(ObjectProvider.class);
        org.mockito.Mockito.when(empty.orderedStream()).thenAnswer(inv -> List.of().stream());
        return new RealtimeStreamHub(
                new RealtimeProperties(),
                new ObjectMapper(),
                FIXED_CLOCK,
                empty,
                () -> new SseEmitter(60_000L),
                Runnable::run);
    }

    @Test
    void publishAfterCommitDefersUntilCommitAndSuppressesOnRollback() {
        RealtimeSignalBroadcaster broadcaster = mock(RealtimeSignalBroadcaster.class);
        RealtimeStreamHub hub = createHub();
        DefaultRealtimeSignalPublisher publisher =
                new DefaultRealtimeSignalPublisher(broadcaster, hub);
        RealtimeSignal signal =
                RealtimeSignal.thin(
                        "notification.changed", "n-1", "e-1", OffsetDateTime.now(FIXED_CLOCK));

        // Simulate rollback
        TransactionSynchronizationManager.initSynchronization();
        publisher.publishAfterCommit("user-1", signal);
        verify(broadcaster, never()).broadcast(anyString(), org.mockito.ArgumentMatchers.any());
        for (TransactionSynchronization sync :
                TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
        TransactionSynchronizationManager.clearSynchronization();
        verify(broadcaster, never()).broadcast(anyString(), org.mockito.ArgumentMatchers.any());

        // Simulate commit
        TransactionSynchronizationManager.initSynchronization();
        publisher.publishAfterCommit("user-1", signal);
        verify(broadcaster, never()).broadcast(anyString(), org.mockito.ArgumentMatchers.any());
        for (TransactionSynchronization sync :
                TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        TransactionSynchronizationManager.clearSynchronization();
        verify(broadcaster).broadcast("user-1", signal);
    }

    @Test
    void fallsBackToLocalDeliveryWhenBroadcasterFails() {
        RealtimeSignalBroadcaster failingBroadcaster = mock(RealtimeSignalBroadcaster.class);
        doThrow(new RuntimeException("RabbitMQ connection refused"))
                .when(failingBroadcaster)
                .broadcast(anyString(), org.mockito.ArgumentMatchers.any());

        RealtimeStreamHub hub = createHub();
        List<RealtimeFrame> received = new CopyOnWriteArrayList<>();
        hub.createSubscription("user-1", null, true, received::add);

        DefaultRealtimeSignalPublisher publisher =
                new DefaultRealtimeSignalPublisher(failingBroadcaster, hub);
        RealtimeSignal signal =
                RealtimeSignal.thin(
                        "notification.changed", "n-2", "e-2", OffsetDateTime.now(FIXED_CLOCK));

        publisher.publish("user-1", signal);

        assertThat(received)
                .extracting(RealtimeFrame::eventType)
                .containsExactly("stream.init", "notification.changed");
    }

    @Test
    void fansOutPublishedSignalAcrossTwoSimulatedBackendReplicas() {
        RealtimeStreamHub replica1Hub = createHub();
        RealtimeStreamHub replica2Hub = createHub();
        ObjectMapper mapper = new ObjectMapper();
        RealtimeProperties properties = new RealtimeProperties();

        List<RealtimeFrame> replica2Frames = new CopyOnWriteArrayList<>();
        replica2Hub.createSubscription("user-shared", null, true, replica2Frames::add);

        RealtimeSignalFanoutListener replica1Listener =
                new RealtimeSignalFanoutListener(replica1Hub, mapper);
        RealtimeSignalFanoutListener replica2Listener =
                new RealtimeSignalFanoutListener(replica2Hub, mapper);

        RabbitTemplate simulatedFanout = mock(RabbitTemplate.class);
        doAnswer(
                        inv -> {
                            String json = inv.getArgument(2);
                            replica1Listener.onRealtimeSignal(json);
                            replica2Listener.onRealtimeSignal(json);
                            return null;
                        })
                .when(simulatedFanout)
                .convertAndSend(eq(properties.getFanoutExchange()), eq(""), anyString());

        RabbitRealtimeSignalBroadcaster replica1Broadcaster =
                new RabbitRealtimeSignalBroadcaster(simulatedFanout, mapper, properties);
        DefaultRealtimeSignalPublisher replica1Publisher =
                new DefaultRealtimeSignalPublisher(replica1Broadcaster, replica1Hub);

        replica1Publisher.publish(
                "user-shared",
                RealtimeSignal.thin(
                        "notification.changed", "n-replica", "evt-9", OffsetDateTime.now(FIXED_CLOCK)));

        assertThat(replica1Hub.getActiveSubscriberCount("user-shared")).isZero();
        assertThat(replica2Frames)
                .extracting(RealtimeFrame::eventType)
                .containsExactly("stream.init", "notification.changed");
    }

    @Test
    void revocationClosesLocalSubscriptionsImmediatelyAndTargetsTheSameFamilyOnOtherReplicas() {
        UUID userId = UUID.randomUUID();
        String subscriberId = userId.toString();
        UUID revokedFamily = UUID.randomUUID();
        UUID activeFamily = UUID.randomUUID();
        RealtimeStreamHub localHub = createHub();
        RealtimeStreamHub remoteHub = createHub();
        localHub.createSubscription(subscriberId, revokedFamily, null, false, null);
        remoteHub.createSubscription(subscriberId, revokedFamily, null, false, null);
        List<RealtimeFrame> survivingFrames = new CopyOnWriteArrayList<>();
        remoteHub.createSubscription(subscriberId, activeFamily, null, false, survivingFrames::add);

        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        ObjectMapper mapper = new ObjectMapper();
        RealtimeProperties properties = new RealtimeProperties();
        var broadcaster = new RabbitRealtimeSignalBroadcaster(rabbit, mapper, properties);
        var revocations = new RealtimeSessionRevocationListener(broadcaster, localHub);

        revocations.onSessionRevoked(new SessionRevokedEvent(userId, revokedFamily));

        assertThat(localHub.getActiveSubscriberCount(subscriberId)).isZero();
        assertThat(remoteHub.getActiveSubscriberCount(subscriberId)).isEqualTo(2);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(rabbit).convertAndSend(eq(properties.getFanoutExchange()), eq(""), payload.capture());
        new RealtimeSignalFanoutListener(remoteHub, mapper).onRealtimeSignal(payload.getValue());
        remoteHub.deliverSignalLocal(
                subscriberId, RealtimeSignal.thin("notification.changed", OffsetDateTime.now(FIXED_CLOCK)));

        assertThat(remoteHub.getActiveSubscriberCount(subscriberId)).isEqualTo(1);
        assertThat(survivingFrames).extracting(RealtimeFrame::eventType).containsExactly("notification.changed");
    }
}
