package kakeibo.contexts.dataportability.shared.infrastructure;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.domain.CsvImportStatus;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ExportFileCleanupTaskTest {

    private ExportJobRepository exportJobs;
    private CsvImportSessionRepository importSessions;
    private RestoreSessionRepository restoreSessions;
    private ExportFileStorage fileStorage;
    private ExportFileCleanupTask cleanupTask;

    @BeforeEach
    void setUp() {
        exportJobs = mock(ExportJobRepository.class);
        importSessions = mock(CsvImportSessionRepository.class);
        restoreSessions = mock(RestoreSessionRepository.class);
        fileStorage = mock(ExportFileStorage.class);
        cleanupTask =
                new ExportFileCleanupTask(exportJobs, importSessions, restoreSessions, fileStorage);
    }

    @Test
    @DisplayName("Should delete expired export files and mark jobs as EXPIRED")
    void shouldPurgeExpiredExports() {
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String filePath = "export-files/job-123.csv";

        ExportJob expiredJob =
                new ExportJob(
                        jobId,
                        userId,
                        ExportType.TRANSACTIONS,
                        ExportFormat.CSV,
                        null,
                        "{}",
                        ExportStatus.COMPLETED,
                        filePath,
                        1024L,
                        10,
                        null,
                        OffsetDateTime.now().minusHours(25),
                        OffsetDateTime.now().minusHours(25),
                        OffsetDateTime.now().minusHours(1),
                        OffsetDateTime.now().minusHours(26));

        when(exportJobs.findExpiredJobs(any(), eq(50))).thenReturn(List.of(expiredJob));
        when(importSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of());
        when(restoreSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of());

        cleanupTask.purgeExpiredFiles();

        verify(fileStorage).deleteIfExists(filePath);
        ArgumentCaptor<ExportJob> jobCaptor = ArgumentCaptor.forClass(ExportJob.class);
        verify(exportJobs).save(jobCaptor.capture());
        Assertions.assertThat(jobCaptor.getValue().status())
                .isEqualTo(ExportStatus.EXPIRED);
    }

    @Test
    @DisplayName("Should delete raw payload and error report files for expired CSV import sessions")
    void shouldPurgeExpiredImportSessions() {
        UUID sessionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String rawPath = "import-sessions/session-123/payload.csv";
        String errorPath = "import-sessions/session-123/error_report.csv";

        CsvImportSession expiredSession =
                new CsvImportSession(
                        sessionId,
                        userId,
                        "test.csv",
                        "sha256",
                        "UTF-8",
                        ',',
                        "PAYPAY",
                        1,
                        "{}",
                        "[]",
                        rawPath,
                        100,
                        90,
                        10,
                        UnmatchedFieldStrategy.STRICT,
                        CsvImportStatus.COMMITTED,
                        90,
                        10,
                        0,
                        0,
                        errorPath,
                        null,
                        null,
                        OffsetDateTime.now().minusHours(26),
                        OffsetDateTime.now().minusHours(1));

        when(exportJobs.findExpiredJobs(any(), eq(50))).thenReturn(List.of());
        when(importSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of(expiredSession));
        when(restoreSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of());

        cleanupTask.purgeExpiredFiles();

        verify(fileStorage).deleteIfExists(rawPath);
        verify(fileStorage).deleteIfExists(errorPath);

        ArgumentCaptor<CsvImportSession> sessionCaptor =
                ArgumentCaptor.forClass(CsvImportSession.class);
        verify(importSessions).save(sessionCaptor.capture());
        CsvImportSession updated = sessionCaptor.getValue();
        Assertions.assertThat(updated.status()).isEqualTo(CsvImportStatus.EXPIRED);
        Assertions.assertThat(updated.rawPayloadPath()).isNull();
        Assertions.assertThat(updated.errorReportPath()).isNull();
    }

    @Test
    @DisplayName("Should delete temporary file and mark expired restore sessions as EXPIRED")
    void shouldPurgeExpiredRestoreSessions() {
        UUID sessionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String filePath = "sessions/backup.zip";

        RestoreSession expiredSession =
                new RestoreSession(
                        sessionId,
                        userId,
                        RestoreStrategy.CLEAN_RESTORE,
                        RestoreStatus.COMMITTED,
                        "{}",
                        "{}",
                        filePath,
                        null,
                        OffsetDateTime.now().minusHours(26),
                        OffsetDateTime.now().minusHours(25),
                        OffsetDateTime.now().minusHours(1));

        when(exportJobs.findExpiredJobs(any(), eq(50))).thenReturn(List.of());
        when(importSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of());
        when(restoreSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of(expiredSession));

        cleanupTask.purgeExpiredFiles();

        verify(fileStorage).deleteIfExists(filePath);

        ArgumentCaptor<RestoreSession> sessionCaptor = ArgumentCaptor.forClass(RestoreSession.class);
        verify(restoreSessions).save(sessionCaptor.capture());
        RestoreSession updated = sessionCaptor.getValue();
        Assertions.assertThat(updated.status()).isEqualTo(RestoreStatus.EXPIRED);
        Assertions.assertThat(updated.filePath()).isNull();
    }

    @Test
    @DisplayName("Should skip cleanup when no expired records are found")
    void shouldSkipWhenNoExpiredRecords() {
        when(exportJobs.findExpiredJobs(any(), eq(50))).thenReturn(List.of());
        when(importSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of());
        when(restoreSessions.findExpiredSessions(any(), eq(50))).thenReturn(List.of());

        cleanupTask.purgeExpiredFiles();

        verify(fileStorage, never()).deleteIfExists(any());
        verify(exportJobs, never()).save(any());
        verify(importSessions, never()).save(any());
        verify(restoreSessions, never()).save(any());
    }
}
