package kakeibo.api.controller;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.export.ExportDtos.CreateTransactionExportRequest;
import kakeibo.api.contract.export.ExportDtos.ExportJobListResponse;
import kakeibo.api.contract.export.ExportDtos.ExportJobResponse;
import kakeibo.contexts.dataportability.csv.application.CsvExportService;
import kakeibo.contexts.dataportability.csv.application.CsvExportService.DownloadResult;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Exposes REST endpoints for initiating export jobs, querying status, and streaming file downloads.
 */
@RestController
@RequestMapping("/export")
public class ExportController {

    private final CsvExportService csvExportService;
    private final kakeibo.contexts.dataportability.backup.application.BackupExportService
            backupExportService;

    /** Constructs the export REST delivery boundary. */
    public ExportController(
            CsvExportService csvExportService,
            kakeibo.contexts.dataportability.backup.application.BackupExportService backupExportService) {
        this.csvExportService = csvExportService;
        this.backupExportService = backupExportService;
    }

    /** Initiates an asynchronous transaction export job in the requested format. */
    @PostMapping("/transactions")
    @MutationAction("export.transactions")
    public ResponseEntity<ExportJobResponse> createTransactionExport(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) CreateTransactionExportRequest request) {

        CreateTransactionExportRequest safeRequest =
                request != null
                        ? request
                        : new CreateTransactionExportRequest(null, null, null, null, null, null, null);

        ExportJob job = csvExportService.createExportJob(principal.id(), safeRequest.toFilter());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ExportJobResponse.fromDomain(job));
    }

    /** Initiates an asynchronous full backup export job. */
    @PostMapping("/backup")
    @MutationAction("export.backup")
    public ResponseEntity<ExportJobResponse> createBackupExport(
            @AuthenticationPrincipal UserPrincipal principal) {
        ExportJob job = backupExportService.queueBackup(principal.id());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ExportJobResponse.fromDomain(job));
    }

    /** Lists the most recent export jobs submitted by the authenticated user. */
    @GetMapping("/jobs")
    public ResponseEntity<ExportJobListResponse> listJobs(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "10") int limit) {

        List<ExportJobResponse> jobs =
                csvExportService.listRecentJobs(principal.id(), limit).stream()
                        .map(ExportJobResponse::fromDomain)
                        .toList();

        return ResponseEntity.ok(new ExportJobListResponse(jobs));
    }

    /** Retrieves the real-time status and diagnostics of a specific export job. */
    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<ExportJobResponse> getJob(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID jobId) {

        return csvExportService
                .getJob(principal.id(), jobId)
                .map(job -> ResponseEntity.ok(ExportJobResponse.fromDomain(job)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Streams the generated export artifact file to the client for download. */
    @GetMapping(value = "/jobs/{jobId}/download", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<StreamingResponseBody> downloadJob(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID jobId)
            throws IOException {

        DownloadResult result = csvExportService.downloadJob(principal.id(), jobId);

        StreamingResponseBody body =
                outputStream -> {
                    try (InputStream is = result.inputStream()) {
                        is.transferTo(outputStream);
                    }
                };

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + result.filename() + "\"")
                .contentType(MediaType.parseMediaType(result.mediaType()))
                .contentLength(result.fileSizeBytes())
                .body(body);
    }
}
