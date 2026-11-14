package kakeibo.contexts.notifications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.realtime.RealtimeSignal;
import kakeibo.platform.realtime.RealtimeSignalPublisher;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** Unit tests for {@link NotificationRealtimeAdapter} and {@link NotificationProjectionService}. */
class NotificationRealtimeAdapterTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-11-14T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Test
    void mapsNotificationInboxChangedEventToThinSignal() {
        RealtimeSignalPublisher signalPublisher = mock(RealtimeSignalPublisher.class);
        NotificationRealtimeAdapter adapter = new NotificationRealtimeAdapter(signalPublisher);

        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
        adapter.onInboxChanged(new NotificationInboxChangedEvent(userId, "notif-1", "src-1", now));

        ArgumentCaptor<RealtimeSignal> signalCaptor = ArgumentCaptor.forClass(RealtimeSignal.class);
        verify(signalPublisher).publish(eq(userId), signalCaptor.capture());

        RealtimeSignal signal = signalCaptor.getValue();
        assertThat(signal.type()).isEqualTo("notification.changed");
        assertThat(signal.schemaVersion()).isEqualTo(1);
        assertThat(signal.resourceId()).isEqualTo("notif-1");
        assertThat(signal.eventId()).isEqualTo("src-1");
        assertThat(signal.occurredAt()).isEqualTo(now);
        assertThat(signal.payload()).isEmpty();
    }

    @Test
    void projectionServiceRaisesEventOnlyOnCreatedAndSuppressesDuplicate() {
        NotificationRepository repository = mock(NotificationRepository.class);
        UuidGenerator uuidGenerator = new UuidGenerator();
        ApplicationEventPublisher appPublisher = mock(ApplicationEventPublisher.class);

        NotificationProjectionService service =
                new NotificationProjectionService(
                        repository, uuidGenerator, appPublisher, FIXED_CLOCK);

        UUID userId = UUID.randomUUID();
        NotificationProjection projection =
                new NotificationProjection(
                        userId,
                        UUID.randomUUID(),
                        NotificationType.EXPORT_COMPLETED,
                        NotificationCategory.EXPORT,
                        NotificationPriority.LOW,
                        Map.of("exportJobId", "job-1"),
                        NotificationActionType.VIEW_EXPORT_JOB,
                        Map.of("exportJobId", "job-1"),
                        "dedup-1",
                        OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));

        when(repository.insertIfAbsent(eq(projection), any(UUID.class)))
                .thenReturn(true)
                .thenReturn(false);

        assertThat(service.project(projection)).isEqualTo(ProjectionResult.CREATED);
        assertThat(service.project(projection)).isEqualTo(ProjectionResult.ALREADY_PROJECTED);

        verify(appPublisher).publishEvent(any(NotificationInboxChangedEvent.class));
    }
}
