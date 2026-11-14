package kakeibo.contexts.notifications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests for NotificationQueryService pagination clamping and unread count querying. */
@ExtendWith(MockitoExtension.class)
class NotificationQueryServiceTest {

    @Mock private NotificationRepository repository;

    private NotificationQueryService service;

    @BeforeEach
    void setUp() {
        service = new NotificationQueryService(repository);
    }

    @Test
    void listClampsNegativePageToZeroAndOversizedPageSizeToMax() {
        UUID userId = UUID.randomUUID();
        NotificationPage expectedPage = new NotificationPage(List.of(), 0, 100, 0);
        when(repository.list(userId, NotificationFilter.ALL, 0, 100)).thenReturn(expectedPage);

        NotificationPage result =
                service.list(
                        new NotificationQueryService.ListNotificationsQuery(
                                userId, NotificationFilter.ALL, -5, 500));

        assertThat(result).isEqualTo(expectedPage);
        verify(repository).list(userId, NotificationFilter.ALL, 0, 100);
    }

    @Test
    void listDefaultsFilterToAllWhenNull() {
        UUID userId = UUID.randomUUID();
        NotificationPage expectedPage = new NotificationPage(List.of(), 0, 20, 0);
        when(repository.list(userId, NotificationFilter.ALL, 0, 20)).thenReturn(expectedPage);

        NotificationPage result =
                service.list(new NotificationQueryService.ListNotificationsQuery(userId, null, 0, 20));

        assertThat(result).isEqualTo(expectedPage);
        verify(repository).list(userId, NotificationFilter.ALL, 0, 20);
    }

    @Test
    void listDefaultsNonPositiveSizeToDefaultSize() {
        UUID userId = UUID.randomUUID();
        NotificationPage expectedPage = new NotificationPage(List.of(), 2, 20, 0);
        when(repository.list(userId, NotificationFilter.UNREAD, 2, 20)).thenReturn(expectedPage);

        NotificationPage result =
                service.list(
                        new NotificationQueryService.ListNotificationsQuery(
                                userId, NotificationFilter.UNREAD, 2, 0));

        assertThat(result).isEqualTo(expectedPage);
        verify(repository).list(userId, NotificationFilter.UNREAD, 2, 20);
    }

    @Test
    void countUnreadDelegatesToRepository() {
        UUID userId = UUID.randomUUID();
        when(repository.countUnread(userId)).thenReturn(7L);

        NotificationQueryService.UnreadCount unread = service.countUnread(userId);

        assertThat(unread.count()).isEqualTo(7L);
        verify(repository).countUnread(userId);
    }
}
