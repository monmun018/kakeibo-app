package kakeibo.contexts.notifications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit test for bounded, strict-cutoff notification retention purging. */
@ExtendWith(MockitoExtension.class)
class NotificationRetentionServiceTest {

    @Mock private NotificationRepository repository;

    @Test
    void deletesOnlyRowsStrictlyOlderThanTheConfiguredCutoff() {
        Clock clock = Clock.fixed(Instant.parse("2026-08-30T00:00:00Z"), ZoneOffset.UTC);
        when(repository.deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500))
                .thenReturn(2);

        assertThat(new NotificationRetentionService(repository, clock, 90, 500).purgeExpired())
                .isEqualTo(2);
        verify(repository, times(1))
                .deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500);
    }

    @Test
    void returnsZeroWhenNoRowsAreExpired() {
        Clock clock = Clock.fixed(Instant.parse("2026-08-30T00:00:00Z"), ZoneOffset.UTC);
        when(repository.deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500))
                .thenReturn(0);

        assertThat(new NotificationRetentionService(repository, clock, 90, 500).purgeExpired())
                .isZero();
        verify(repository, times(1))
                .deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500);
    }

    @Test
    void purgesInBatchesUntilExhausted() {
        Clock clock = Clock.fixed(Instant.parse("2026-08-30T00:00:00Z"), ZoneOffset.UTC);
        when(repository.deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500))
                .thenReturn(500, 300);

        assertThat(new NotificationRetentionService(repository, clock, 90, 500).purgeExpired())
                .isEqualTo(800);
        verify(repository, times(2))
                .deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500);
    }
}
