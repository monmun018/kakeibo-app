package com.example.kakeibo.contexts.identity.infrastructure.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshRotationRequestRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ExpiredRefreshReplayCleanupTest {

    @Test
    void physicallyDeletesOnlyRowsExpiredAtTheCurrentCutoff() {
        RefreshRotationRequestRepository repository = mock(RefreshRotationRequestRepository.class);
        Instant now = Instant.parse("2026-07-19T08:00:00Z");
        OffsetDateTime cutoff = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        when(repository.deleteExpired(cutoff)).thenReturn(3);
        ExpiredRefreshReplayCleanup cleanup = new ExpiredRefreshReplayCleanup(
                repository, Clock.fixed(now, ZoneOffset.UTC));

        int deleted = cleanup.deleteExpiredReplays();

        assertThat(deleted).isEqualTo(3);
        verify(repository).deleteExpired(cutoff);
    }
}
