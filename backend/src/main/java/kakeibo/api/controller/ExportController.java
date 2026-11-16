package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.export.ExportDtos.CreateTransactionExportRequest;
import kakeibo.api.contract.export.ExportDtos.ExportJobListResponse;
import kakeibo.api.contract.export.ExportDtos.ExportJobResponse;
import kakeibo.contexts.dataportability.backup.application.BackupExportService;
import kakeibo.contexts.dataportability.csv.application.CsvExportService;
import kakeibo.contexts.dataportability.csv.application.CsvExportService.DownloadMetadata;
import kakeibo.contexts.dataportability.csv.application.CsvExportService.DownloadResult;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.observability.RequestCorrelationFilter;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Exposes REST endpoints for initiating export jobs, querying status, and streaming file downloads.
 */
@RestController
@RequestMapping("/export")
public class ExportController {

    private final CsvExportService csvExportService;
    private final BackupExportService backupExportService;

    /** Constructs the export REST delivery boundary. */
    public ExportController(
            CsvExportService csvExportService, BackupExportService backupExportService) {
        this.csvExportService = csvExportService;
        this.backupExportService = backupExportService;
    }

    /** Initiates an asynchronous transaction export job after step-up verification. */
    @PostMapping("/transactions")
    @MutationAction("export.transactions")
    public ResponseEntity<ExportJobResponse> createTransactionExport(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) CreateTransactionExportRequest request,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest) {

        CreateTransactionExportRequest safeRequest =
                request != null
                        ? request
                        : new CreateTransactionExportRequest(null, null, null, null, null, null, null);

        ExportJob job =
                csvExportService.createExportJob(
                        principal.id(),
                        principal.familyId(),
                        safeRequest.toFilter(),
                        reauthProof,
                        correlationId(servletRequest));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ExportJobResponse.fromDomain(job));
    }

    /** Initiates an asynchronous full backup export job after step-up verification. */
    @PostMapping("/backup")
    @MutationAction("export.backup")
    public ResponseEntity<ExportJobResponse> createBackupExport(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest) {
        ExportJob job =
                backupExportService.queueBackup(
                        principal.id(),
                        principal.familyId(),
                        reauthProof,
                        correlationId(servletRequest));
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

    /**
     * Streams the generated export artifact file after consuming a step-up proof. {@code HEAD} and
     * browser prefetch probes preserve the step-up proof unconsumed.
     */
    @GetMapping(value = "/jobs/{jobId}/download", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<StreamingResponseBody> downloadJob(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID jobId,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest)
            throws IOException {

        if (isPrefetch(servletRequest)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Prefetch is not permitted for protected export downloads");
        }

        if (servletRequest != null && HttpMethod.HEAD.matches(servletRequest.getMethod())) {
            DownloadMetadata metadata = csvExportService.inspectDownloadMetadata(principal.id(), jobId);
            return ResponseEntity.ok()
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + metadata.filename() + "\"")
                    .contentType(MediaType.parseMediaType(metadata.mediaType()))
                    .contentLength(metadata.fileSizeBytes())
                    .build();
        }

        DownloadResult result =
                csvExportService.downloadJob(
                        principal.id(),
                        principal.familyId(),
                        jobId,
                        reauthProof,
                        correlationId(servletRequest));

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

    private boolean isPrefetch(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String purpose = request.getHeader("Purpose");
        String secPurpose = request.getHeader("Sec-Purpose");
        return "prefetch".equalsIgnoreCase(purpose)
                || "prefetch".equalsIgnoreCase(secPurpose)
                || request.getHeader("Next-Router-Prefetch") != null;
    }

    private String correlationId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }
}
