package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.api.contract.export.CsvImportDtos.UpdateSessionConfigRequest;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.CommitResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.UploadPreviewResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService.ErrorReportDownloadResult;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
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
    @DisplayName("GET /import/csv/presets returns registered preset descriptors")
    void listPresetsReturnsRegisteredDescriptors() {
        CsvImportCommandService commands = mock(CsvImportCommandService.class);
        CsvImportQueryService queries = mock(CsvImportQueryService.class);
        CsvImportController controller = new CsvImportController(commands, queries);

        when(commands.listPresets())
                .thenReturn(
                        List.of(
                                new CsvPresetDescriptor(
                                        "PAYPAY",
                                        1,
                                        "PayPay",
                                        "PayPay CSV",
                                        List.of("UTF-8"),
                                        List.of(","),
                                        List.of())));

        var response = controller.listPresets();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().presets()).hasSize(1);
        assertThat(response.getBody().presets().getFirst().presetId()).isEqualTo("PAYPAY");
    }

    @Test
    @DisplayName("POST /import/csv/upload handles multipart CSV file and returns preset preview")
    void uploadFileReturnsPreview() throws Exception {
        CsvImportCommandService commands = mock(CsvImportCommandService.class);
        CsvImportQueryService queries = mock(CsvImportQueryService.class);
        CsvImportController controller = new CsvImportController(commands, queries);

        MockMultipartFile file =
                new MockMultipartFile(
                        "file",
                        "paypay.csv",
                        "text/csv",
                        "Date & Time,Amount Outgoing (Yen)\n".getBytes(StandardCharsets.UTF_8));

        UploadPreviewResult preview =
                new UploadPreviewResult(
                        SESSION_ID,
                        "PAYPAY",
                        1,
                        "PayPay (JP / EN)",
                        "UTF-8",
                        ",",
                        List.of("Date & Time", "Amount Outgoing (Yen)"),
                        List.of(List.of("2026/10/01 09:15:30", "1500")),
                        1,
                        Map.of("accountMode", "SINGLE_ACCOUNT", "includePointTransactions", false),
                        Map.of("paypay", Map.of("methods", List.of())));

        when(commands.uploadAndPreview(eq(USER_ID), eq("paypay.csv"), any(), isNull()))
                .thenReturn(preview);

        var response = controller.uploadFile(principal(), file, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().sessionId()).isEqualTo(SESSION_ID);
        assertThat(response.getBody().presetId()).isEqualTo("PAYPAY");
        assertThat(response.getBody().schemaVersion()).isEqualTo(1);
        assertThat(response.getBody().headers()).containsExactly("Date & Time", "Amount Outgoing (Yen)");
    }

    @Test
    @DisplayName("POST /import/csv/sessions/{id}/commit executes commit and returns four counts")
    void commitSessionReturnsOutcome() {
        CsvImportCommandService commands = mock(CsvImportCommandService.class);
        CsvImportQueryService queries = mock(CsvImportQueryService.class);
        CsvImportController controller = new CsvImportController(commands, queries);

        CommitResult result = new CommitResult(SESSION_ID, 47, 3, 12, 5, true);
        when(commands.commitImport(USER_ID, SESSION_ID)).thenReturn(result);

        var response = controller.commitImport(principal(), SESSION_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().importedCount()).isEqualTo(47);
        assertThat(response.getBody().errorCount()).isEqualTo(3);
        assertThat(response.getBody().filteredCount()).isEqualTo(12);
        assertThat(response.getBody().duplicateCount()).isEqualTo(5);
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
                        "import_errors_00000000.csv",
                        "text/csv; charset=UTF-8",
                        errorCsv.length);
        when(queries.downloadErrorReport(USER_ID, SESSION_ID)).thenReturn(downloadResult);

        var response = controller.downloadErrorReport(principal(), SESSION_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StreamingResponseBody body = response.getBody();
        assertThat(body).isNotNull();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        body.writeTo(output);
        assertThat(output.toByteArray()).isEqualTo(errorCsv);
    }

    @Test
    @DisplayName("UpdateSessionConfigRequest rejects unknown unmatchedStrategy")
    void rejectsUnknownStrategy() {
        UpdateSessionConfigRequest req = new UpdateSessionConfigRequest(Map.of(), "UNKNOWN", null);
        org.assertj.core.api.Assertions.assertThatThrownBy(req::toStrategy)
                .isInstanceOf(IllegalArgumentException.class);
    }

    private UserPrincipal principal() {
        return new UserPrincipal(USER_ID, "test@example.com", "USER");
    }
}
