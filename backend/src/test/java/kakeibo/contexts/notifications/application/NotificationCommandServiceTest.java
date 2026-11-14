package kakeibo.contexts.notifications.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/** Unit tests for authenticated notification mutation command service. */
@ExtendWith(MockitoExtension.class)
class NotificationCommandServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-08-30T12:00:00Z");
    private static final OffsetDateTime NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock private NotificationRepository repository;
    @Mock private ApplicationEventPublisher eventPublisher;

    private NotificationCommandService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        service = new NotificationCommandService(repository, clock, eventPublisher);
    }

    @Test
    void markReadUsesTheAuthenticatedOwnerAndEmitsWhenChanged() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.markReadWithStatus(userId, notificationId, NOW))
                .thenReturn(NotificationMutationStatus.CHANGED);

        service.markRead(userId, notificationId);

        verify(repository).markReadWithStatus(userId, notificationId, NOW);
        verify(eventPublisher).publishEvent(any(NotificationInboxChangedEvent.class));
    }

    @Test
    void markReadDoesNotEmitWhenAlreadyRead() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.markReadWithStatus(userId, notificationId, NOW))
                .thenReturn(NotificationMutationStatus.UNCHANGED);

        service.markRead(userId, notificationId);

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void markReadThrowsNotFoundWhenMissingOrForeign() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.markReadWithStatus(userId, notificationId, NOW))
                .thenReturn(NotificationMutationStatus.NOT_FOUND);

        assertThatThrownBy(() -> service.markRead(userId, notificationId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Notification not found");

        verify(repository).markReadWithStatus(userId, notificationId, NOW);
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void dismissUsesTheAuthenticatedOwnerAndEmitsWhenChanged() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.dismissWithStatus(userId, notificationId, NOW))
                .thenReturn(NotificationMutationStatus.CHANGED);

        service.dismiss(userId, notificationId);

        verify(repository).dismissWithStatus(userId, notificationId, NOW);
        verify(eventPublisher).publishEvent(any(NotificationInboxChangedEvent.class));
    }

    @Test
    void dismissDoesNotEmitWhenAlreadyDismissed() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.dismissWithStatus(userId, notificationId, NOW))
                .thenReturn(NotificationMutationStatus.UNCHANGED);

        service.dismiss(userId, notificationId);

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void foreignOrMissingNotificationUsesTheSameNotFoundContract() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.dismissWithStatus(userId, notificationId, NOW))
                .thenReturn(NotificationMutationStatus.NOT_FOUND);

        assertThatThrownBy(() -> service.dismiss(userId, notificationId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Notification not found");

        verify(repository).dismissWithStatus(userId, notificationId, NOW);
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void markAllReadEmitsOnceOnlyWhenRowsUpdated() {
        UUID userId = UUID.randomUUID();
        when(repository.markAllRead(userId, NOW)).thenReturn(5);

        service.markAllRead(userId);

        verify(repository).markAllRead(userId, NOW);
        verify(eventPublisher).publishEvent(any(NotificationInboxChangedEvent.class));
    }

    @Test
    void markAllReadDoesNotEmitWhenZeroRowsUpdated() {
        UUID userId = UUID.randomUUID();
        when(repository.markAllRead(userId, NOW)).thenReturn(0);

        service.markAllRead(userId);

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void dismissAllEmitsOnceOnlyWhenRowsUpdated() {
        UUID userId = UUID.randomUUID();
        when(repository.dismissAll(userId, NOW)).thenReturn(3);

        service.dismissAll(userId);

        verify(repository).dismissAll(userId, NOW);
        verify(eventPublisher).publishEvent(any(NotificationInboxChangedEvent.class));
    }

    @Test
    void dismissAllDoesNotEmitWhenZeroRowsUpdated() {
        UUID userId = UUID.randomUUID();
        when(repository.dismissAll(userId, NOW)).thenReturn(0);

        service.dismissAll(userId);

        verify(eventPublisher, never()).publishEvent(any());
    }
}
