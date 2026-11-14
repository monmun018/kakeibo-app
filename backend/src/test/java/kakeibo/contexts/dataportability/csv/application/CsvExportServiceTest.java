package kakeibo.contexts.dataportability.csv.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class CsvExportServiceTest {

    private ExportJobRepository exportJobs;
    private ExportFileStorage fileStorage;
    private ObjectMapper objectMapper;
    private CsvExportService exportService;

    @BeforeEach
    void setUp() {
        exportJobs = mock(ExportJobRepository.class);
        fileStorage = mock(ExportFileStorage.class);
        objectMapper = new ObjectMapper();
        exportService = new CsvExportService(exportJobs, fileStorage, objectMapper);
    }

    @Test
    @DisplayName("Should create QUEUED export job with 24h expiration")
    void shouldCreateQueuedExportJob() {
        UUID userId = UUID.randomUUID();
        TransactionExportFilter filter =
                new TransactionExportFilter(
                        LocalDate.of(2026, 8, 1),
                        LocalDate.of(2026, 8, 31),
                        null,
                        null,
                        "expense",
                        ExportScope.FILTERED,
                        ExportFormat.CSV);

        when(exportJobs.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ExportJob job = exportService.createExportJob(userId, filter);

        assertThat(job.userId()).isEqualTo(userId);
        assertThat(job.exportType()).isEqualTo(ExportType.TRANSACTIONS);
        assertThat(job.format()).isEqualTo(ExportFormat.CSV);
        assertThat(job.status()).isEqualTo(ExportStatus.QUEUED);
        assertThat(job.expiresAt()).isAfter(job.createdAt().plusHours(23));

        verify(exportJobs).save(any(ExportJob.class));
    }

    @Test
    @DisplayName("Should return download stream when job is COMPLETED")
    void shouldReturnDownloadStreamWhenCompleted() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        ExportJob job =
                new ExportJob(
                        jobId,
                        userId,
                        ExportType.TRANSACTIONS,
                        ExportFormat.CSV,
                        ExportScope.ALL,
                        "{}",
                        ExportStatus.COMPLETED,
                        "/tmp/export.csv",
                        1024L,
                        10,
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        OffsetDateTime.now().plusDays(1),
                        OffsetDateTime.now());

        when(exportJobs.findByIdAndUserId(jobId, userId)).thenReturn(Optional.of(job));
        when(fileStorage.openInputStream("/tmp/export.csv"))
                .thenReturn(new ByteArrayInputStream("test".getBytes()));

        CsvExportService.DownloadResult result = exportService.downloadJob(userId, jobId);

        assertThat(result.filename()).isEqualTo("transactions_" + jobId + ".csv");
        assertThat(result.mediaType()).isEqualTo("text/csv; charset=UTF-8");
        assertThat(result.fileSizeBytes()).isEqualTo(1024L);
    }

    @Test
    @DisplayName("Should throw when downloading incomplete job")
    void shouldThrowWhenDownloadingIncompleteJob() {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        ExportJob job =
                new ExportJob(
                        jobId,
                        userId,
                        ExportType.TRANSACTIONS,
                        ExportFormat.CSV,
                        ExportScope.ALL,
                        "{}",
                        ExportStatus.PROCESSING,
                        null,
                        0L,
                        0,
                        null,
                        OffsetDateTime.now(),
                        null,
                        OffsetDateTime.now().plusDays(1),
                        OffsetDateTime.now());

        when(exportJobs.findByIdAndUserId(jobId, userId)).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> exportService.downloadJob(userId, jobId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not ready for download");
    }
}
