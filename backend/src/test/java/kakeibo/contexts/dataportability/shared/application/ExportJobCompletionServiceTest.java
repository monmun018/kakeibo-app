package kakeibo.contexts.dataportability.shared.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Tests transactional terminal state recording and outbox event publishing for export jobs. */
@ExtendWith(MockitoExtension.class)
class ExportJobCompletionServiceTest {

    private static final UUID JOB_ID = UUID.fromString("00000000-0000-7000-8000-000000000010");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000011");
    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-7000-8000-000000000012");
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);

    @Mock private ExportJobRepository jobs;
    @Mock private ExportJobEvents events;
    @Mock private UuidGenerator ids;

    private ExportJobCompletionService service;

    @BeforeEach
    void setUp() {
        service = new ExportJobCompletionService(jobs, events, ids);
    }

    @Test
    void completesJobAndEmitsCompletedEventAtomically() {
        ExportJob running = createRunningJob(ExportType.BACKUP);
        when(jobs.findById(JOB_ID)).thenReturn(Optional.of(running));
        when(jobs.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(ids.generate()).thenReturn(EVENT_ID);

        ExportJob completed = service.complete(JOB_ID, "/path/to/backup.zip", 2048L, 42, NOW);

        assertThat(completed.status()).isEqualTo(ExportStatus.COMPLETED);
        assertThat(completed.filePath()).isEqualTo("/path/to/backup.zip");
        assertThat(completed.fileSizeBytes()).isEqualTo(2048L);
        assertThat(completed.rowCount()).isEqualTo(42);
        assertThat(completed.completedAt()).isEqualTo(NOW);

        verify(jobs).save(any(ExportJob.class));
        verify(events)
                .append(new ExportJobCompletedV1(EVENT_ID, USER_ID, JOB_ID, ExportType.BACKUP, NOW));
        verify(events, never()).append(any(ExportJobFailedV1.class));
    }

    @Test
    void failsJobAndEmitsFailedEventAtomically() {
        ExportJob running = createRunningJob(ExportType.TRANSACTIONS);
        when(jobs.findById(JOB_ID)).thenReturn(Optional.of(running));
        when(jobs.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(ids.generate()).thenReturn(EVENT_ID);

        ExportJob failed = service.fail(JOB_ID, "Disk full error", NOW);

        assertThat(failed.status()).isEqualTo(ExportStatus.FAILED);
        assertThat(failed.errorMessage()).isEqualTo("Disk full error");
        assertThat(failed.completedAt()).isEqualTo(NOW);

        verify(jobs).save(any(ExportJob.class));
        verify(events)
                .append(new ExportJobFailedV1(EVENT_ID, USER_ID, JOB_ID, ExportType.TRANSACTIONS, NOW));
        verify(events, never()).append(any(ExportJobCompletedV1.class));
    }

    @Test
    void completeThrowsNotFoundWhenJobMissingAndEmitsNoEvents() {
        when(jobs.findById(JOB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.complete(JOB_ID, "/path/to/file", 100L, 5, NOW))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Export job not found");

        verify(jobs, never()).save(any());
        verify(events, never()).append(any(ExportJobCompletedV1.class));
        verify(events, never()).append(any(ExportJobFailedV1.class));
    }

    @Test
    void failThrowsNotFoundWhenJobMissingAndEmitsNoEvents() {
        when(jobs.findById(JOB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.fail(JOB_ID, "Something went wrong", NOW))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Export job not found");

        verify(jobs, never()).save(any());
        verify(events, never()).append(any(ExportJobCompletedV1.class));
        verify(events, never()).append(any(ExportJobFailedV1.class));
    }

    private ExportJob createRunningJob(ExportType type) {
        return new ExportJob(
                JOB_ID,
                USER_ID,
                type,
                ExportFormat.JSON_ZIP,
                ExportScope.ALL,
                "{}",
                ExportStatus.PROCESSING,
                null,
                null,
                null,
                null,
                NOW.minusMinutes(1),
                null,
                NOW.plusDays(7),
                NOW.minusMinutes(2));
    }
}
