package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.CommitResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.UploadPreviewResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService.ErrorReportDownloadResult;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

class CsvImportControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000601");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000602");

    @Test
    @DisplayName("POST /import/csv/upload handles multipart CSV file and returns preview")
    void uploadFileReturnsPreview() throws Exception {
        CsvImportCommandService commands = mock(CsvImportCommandService.class);
        CsvImportQueryService queries = mock(CsvImportQueryService.class);
        CsvImportController controller = new CsvImportController(commands, queries);

        MockMultipartFile file =
                new MockMultipartFile(
                        "file",
                        "transactions.csv",
                        "text/csv",
                        "Date,Amount\n2026-08-01,1500\n".getBytes(StandardCharsets.UTF_8));

        UploadPreviewResult preview =
                new UploadPreviewResult(
                        SESSION_ID,
                        "UTF-8",
                        ",",
                        List.of("Date", "Amount"),
                        new CsvColumnMapping("Date", "Amount", null, null, null, null, null, null, null, null),
                        List.of(List.of("2026-08-01", "1500")),
                        1);

        when(commands.uploadAndPreview(eq(USER_ID), eq("transactions.csv"), any())).thenReturn(preview);

        var response = controller.uploadFile(principal(), file);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().sessionId()).isEqualTo(SESSION_ID);
        assertThat(response.getBody().detectedEncoding()).isEqualTo("UTF-8");
        assertThat(response.getBody().headers()).containsExactly("Date", "Amount");
    }

    @Test
    @DisplayName("POST /import/csv/sessions/{id}/commit executes commit and returns counts")
    void commitSessionReturnsOutcome() {
        CsvImportCommandService commands = mock(CsvImportCommandService.class);
        CsvImportQueryService queries = mock(CsvImportQueryService.class);
        CsvImportController controller = new CsvImportController(commands, queries);

        CommitResult result = new CommitResult(SESSION_ID, 47, 3, true);
        when(commands.commitImport(USER_ID, SESSION_ID)).thenReturn(result);

        var response = controller.commitImport(principal(), SESSION_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().importedCount()).isEqualTo(47);
        assertThat(response.getBody().errorCount()).isEqualTo(3);
        assertThat(response.getBody().errorReportAvailable()).isTrue();
    }

    @Test
    @DisplayName("GET /import/csv/sessions/{id}/error-report streams error CSV")
    void downloadErrorReportStreamsFile() throws Exception {
        CsvImportCommandService commands = mock(CsvImportCommandService.class);
        CsvImportQueryService queries = mock(CsvImportQueryService.class);
        CsvImportController controller = new CsvImportController(commands, queries);

        byte[] errorCsv = "row_number,error_reason\n5,invalid_date\n".getBytes(StandardCharsets.UTF_8);
        ErrorReportDownloadResult downloadResult =
                new ErrorReportDownloadResult(
                        new ByteArrayInputStream(errorCsv),
                        "import_errors_123.csv",
                        "text/csv; charset=UTF-8",
                        errorCsv.length);

        when(queries.downloadErrorReport(USER_ID, SESSION_ID)).thenReturn(downloadResult);

        var response = controller.downloadErrorReport(principal(), SESSION_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getFirst("Content-Disposition"))
                .contains("import_errors_123.csv");

        ByteArrayOutputStream os = new ByteArrayOutputStream();
        ((StreamingResponseBody) response.getBody()).writeTo(os);
        assertThat(os.toByteArray()).isEqualTo(errorCsv);
    }

    private UserPrincipal principal() {
        return new UserPrincipal(USER_ID, "user@example.test", "USER");
    }
}
