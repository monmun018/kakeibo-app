package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.export.ExportDtos.CreateTransactionExportRequest;
import kakeibo.api.contract.export.ExportDtos.ExportJobResponse;
import kakeibo.contexts.dataportability.backup.application.BackupExportService;
import kakeibo.contexts.dataportability.csv.application.CsvExportService;
import kakeibo.contexts.dataportability.csv.application.CsvExportService.DownloadResult;
import kakeibo.contexts.dataportability.csv.application.TransactionExportFilter;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

class ExportControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000401");
    private static final UUID JOB_ID = UUID.fromString("00000000-0000-7000-8000-000000000402");
    private static final UUID FAMILY_ID = UUID.fromString("00000000-0000-7000-8000-000000000403");

    @Test
    @DisplayName("POST /export/transactions returns 202 ACCEPTED with newly queued job")
    void createTransactionExportReturnsAccepted() {
        CsvExportService exportService = mock(CsvExportService.class);
        BackupExportService backupService = mock(BackupExportService.class);
        ExportController controller = new ExportController(exportService, backupService);

        ExportJob job =
                new ExportJob(
                        JOB_ID,
                        USER_ID,
                        ExportType.TRANSACTIONS,
                        ExportFormat.CSV,
                        ExportScope.FILTERED,
                        "{}",
                        ExportStatus.QUEUED,
                        null,
                        0L,
                        0,
                        null,
                        null,
                        null,
                        OffsetDateTime.now().plusHours(24),
                        OffsetDateTime.now());

        when(exportService.createExportJob(eq(USER_ID), eq(FAMILY_ID), any(), eq("proof-1"), any()))
                .thenReturn(job);

        CreateTransactionExportRequest request =
                new CreateTransactionExportRequest(
                        LocalDate.of(2026, 8, 1),
                        LocalDate.of(2026, 8, 31),
                        null,
                        null,
                        "expense",
                        "FILTERED",
                        "CSV");

        var response =
                controller.createTransactionExport(
                        principal(), request, "proof-1", new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().jobId()).isEqualTo(JOB_ID);
        assertThat(response.getBody().status()).isEqualTo("QUEUED");

        ArgumentCaptor<TransactionExportFilter> filterCaptor =
                ArgumentCaptor.forClass(TransactionExportFilter.class);
        verify(exportService)
                .createExportJob(
                        eq(USER_ID), eq(FAMILY_ID), filterCaptor.capture(), eq("proof-1"), any());
        assertThat(filterCaptor.getValue().from()).isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(filterCaptor.getValue().format()).isEqualTo(ExportFormat.CSV);
    }

    @Test
    @DisplayName("POST /export/backup returns 202 ACCEPTED with queued backup job")
    void createBackupExportReturnsAccepted() {
        CsvExportService exportService = mock(CsvExportService.class);
        BackupExportService backupService = mock(BackupExportService.class);
        ExportController controller = new ExportController(exportService, backupService);

        ExportJob job =
                new ExportJob(
                        JOB_ID,
                        USER_ID,
                        ExportType.BACKUP,
                        ExportFormat.JSON_ZIP,
                        ExportScope.ALL,
                        "{}",
                        ExportStatus.QUEUED,
                        null,
                        0L,
                        0,
                        null,
                        null,
                        null,
                        OffsetDateTime.now().plusHours(24),
                        OffsetDateTime.now());

        when(backupService.queueBackup(eq(USER_ID), eq(FAMILY_ID), eq("proof-2"), any()))
                .thenReturn(job);

        ResponseEntity<ExportJobResponse> response =
                controller.createBackupExport(principal(), "proof-2", new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().exportType()).isEqualTo("BACKUP");
        assertThat(response.getBody().format()).isEqualTo("JSON_ZIP");
    }

    @Test
    @DisplayName("GET /export/jobs lists user's recent jobs")
    void listJobsReturnsUserJobs() {
        CsvExportService exportService = mock(CsvExportService.class);
        BackupExportService backupService = mock(BackupExportService.class);
        ExportController controller = new ExportController(exportService, backupService);

        ExportJob job =
                new ExportJob(
                        JOB_ID,
                        USER_ID,
                        ExportType.TRANSACTIONS,
                        ExportFormat.CSV,
                        ExportScope.ALL,
                        "{}",
                        ExportStatus.COMPLETED,
                        "/path/to/file.csv",
                        2048L,
                        50,
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        OffsetDateTime.now().plusHours(24),
                        OffsetDateTime.now());

        when(exportService.listRecentJobs(USER_ID, 10)).thenReturn(List.of(job));

        var response = controller.listJobs(principal(), 10);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().items()).hasSize(1);
        assertThat(response.getBody().items().get(0).jobId()).isEqualTo(JOB_ID);
        assertThat(response.getBody().items().get(0).rowCount()).isEqualTo(50);
    }

    @Test
    @DisplayName("GET /export/jobs/{jobId}/download returns streaming response")
    void downloadJobReturnsStreamingResponse() throws IOException {
        CsvExportService exportService = mock(CsvExportService.class);
        BackupExportService backupService = mock(BackupExportService.class);
        ExportController controller = new ExportController(exportService, backupService);

        byte[] payload = "test,csv,data\n".getBytes();
        DownloadResult downloadResult =
                new DownloadResult(
                        new ByteArrayInputStream(payload),
                        "transactions_123.csv",
                        "text/csv; charset=UTF-8",
                        (long) payload.length);

        when(exportService.downloadJob(eq(USER_ID), eq(FAMILY_ID), eq(JOB_ID), eq("proof-3"), any()))
                .thenReturn(downloadResult);

        ResponseEntity<StreamingResponseBody> response =
                controller.downloadJob(
                        principal(), JOB_ID, "proof-3", new MockHttpServletRequest("GET", "/export/jobs/" + JOB_ID + "/download"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentLength()).isEqualTo(payload.length);
        assertThat(response.getHeaders().getFirst("Content-Disposition"))
                .contains("transactions_123.csv");

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        response.getBody().writeTo(outputStream);
        assertThat(outputStream.toByteArray()).isEqualTo(payload);
    }

    private UserPrincipal principal() {
        return new UserPrincipal(USER_ID, "user@example.test", "USER", FAMILY_ID);
    }
}
