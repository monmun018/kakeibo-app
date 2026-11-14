package kakeibo.contexts.notifications.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

/** Unit tests for authenticated notification mutation command service. */
@ExtendWith(MockitoExtension.class)
class NotificationCommandServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-08-30T12:00:00Z");
    private static final OffsetDateTime NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock private NotificationRepository repository;

    private NotificationCommandService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        service = new NotificationCommandService(repository, clock);
    }

    @Test
    void markReadUsesTheAuthenticatedOwnerAndOneClockInstant() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.markRead(userId, notificationId, NOW)).thenReturn(true);

        service.markRead(userId, notificationId);

        verify(repository).markRead(userId, notificationId, NOW);
    }

    @Test
    void markReadThrowsNotFoundWhenMissingOrForeign() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.markRead(userId, notificationId, NOW)).thenReturn(false);

        assertThatThrownBy(() -> service.markRead(userId, notificationId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Notification not found");

        verify(repository).markRead(userId, notificationId, NOW);
    }

    @Test
    void dismissUsesTheAuthenticatedOwnerAndOneClockInstant() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.dismiss(userId, notificationId, NOW)).thenReturn(true);

        service.dismiss(userId, notificationId);

        verify(repository).dismiss(userId, notificationId, NOW);
    }

    @Test
    void foreignOrMissingNotificationUsesTheSameNotFoundContract() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        when(repository.dismiss(userId, notificationId, NOW)).thenReturn(false);

        assertThatThrownBy(() -> service.dismiss(userId, notificationId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Notification not found");

        verify(repository).dismiss(userId, notificationId, NOW);
    }

    @Test
    void markAllReadUsesTheAuthenticatedOwnerAndClockInstant() {
        UUID userId = UUID.randomUUID();
        when(repository.markAllRead(userId, NOW)).thenReturn(5);

        service.markAllRead(userId);

        verify(repository).markAllRead(userId, NOW);
    }

    @Test
    void dismissAllUsesTheAuthenticatedOwnerAndClockInstant() {
        UUID userId = UUID.randomUUID();
        when(repository.dismissAll(userId, NOW)).thenReturn(3);

        service.dismissAll(userId);

        verify(repository).dismissAll(userId, NOW);
    }
}
