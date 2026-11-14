package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import kakeibo.contexts.imports.mail.application.port.PurgeCounts;
import kakeibo.contexts.imports.mail.application.port.RetentionCutoffs;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailCandidateRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MailImportRetentionJobTest {
    @Test
    void calculatesStrictRetentionCutoffsFromTheInjectedClock() {
        JpaMailCandidateRepository store = mock(JpaMailCandidateRepository.class);
        MailImportRetentionJob job =
                new MailImportRetentionJob(
                        store, Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC));
        when(store.purgeBefore(any())).thenReturn(new PurgeCounts(1, 2, 3, 4));

        job.purgeExpiredData();

        ArgumentCaptor<RetentionCutoffs> cutoffs = ArgumentCaptor.forClass(RetentionCutoffs.class);
        verify(store).purgeBefore(cutoffs.capture());
        assertThat(cutoffs.getValue().runsBefore()).isEqualTo("2026-07-10T00:00Z");
        assertThat(cutoffs.getValue().verificationBefore()).isEqualTo("2026-08-02T00:00Z");
        assertThat(cutoffs.getValue().auditBefore()).isEqualTo("2026-05-11T00:00Z");
        assertThat(cutoffs.getValue().discardedBefore()).isEqualTo("2026-05-11T00:00Z");
        assertThat(job.lastPurge()).isEqualTo(new PurgeCounts(1, 2, 3, 4));
    }
}
