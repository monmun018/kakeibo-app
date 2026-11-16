package kakeibo.api.controller;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.api.contract.export.CsvImportDtos.CsvCommitResponse;
import kakeibo.api.contract.export.CsvImportDtos.CsvImportHistoryListResponse;
import kakeibo.api.contract.export.CsvImportDtos.CsvImportSessionResponse;
import kakeibo.api.contract.export.CsvImportDtos.CsvPresetListResponse;
import kakeibo.api.contract.export.CsvImportDtos.CsvUploadResponse;
import kakeibo.api.contract.export.CsvImportDtos.UpdateSessionConfigRequest;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.CommitResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.UploadPreviewResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService.ErrorReportDownloadResult;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** Exposes REST endpoints for preset-based CSV import upload, configuration, commit, and history. */
@RestController
@RequestMapping("/import/csv")
public class CsvImportController {

    private final CsvImportCommandService commandService;
    private final CsvImportQueryService queryService;

    /** Constructs the CSV import REST controller boundary. */
    public CsvImportController(
            CsvImportCommandService commandService, CsvImportQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /** Lists all supported CSV presets available for upload. */
    @GetMapping("/presets")
    public ResponseEntity<CsvPresetListResponse> listPresets() {
        return ResponseEntity.ok(new CsvPresetListResponse(commandService.listPresets()));
    }

    /** Uploads a CSV file, matches a registered preset, and creates an initial preview session. */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @MutationAction("import.csv.upload")
    public ResponseEntity<CsvUploadResponse> uploadFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "presetId", required = false) String presetId)
            throws IOException {

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }

        UploadPreviewResult preview =
                commandService.uploadAndPreview(
                        principal.id(), file.getOriginalFilename(), file.getBytes(), presetId);

        return ResponseEntity.ok(
                new CsvUploadResponse(
                        preview.sessionId(),
                        preview.presetId(),
                        preview.schemaVersion(),
                        preview.presetLabel(),
                        preview.detectedEncoding(),
                        preview.detectedDelimiter(),
                        preview.headers(),
                        preview.previewRows(),
                        preview.totalRows(),
                        preview.defaultOptions(),
                        preview.presetMetadata()));
    }

    /** Updates preset configuration options and target account settings for a pending session. */
    @PatchMapping("/sessions/{sessionId}")
    @MutationAction("import.csv.mapping")
    public ResponseEntity<CsvImportSessionResponse> configureSession(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID sessionId,
            @RequestBody UpdateSessionConfigRequest request) {

        CsvImportSession session =
                commandService.configureSession(
                        principal.id(),
                        sessionId,
                        request.presetOptions() != null ? request.presetOptions() : Map.of(),
                        request.toStrategy(),
                        request.targetAccountId());

        return ResponseEntity.ok(CsvImportSessionResponse.fromDomain(session));
    }

    /** Commits all valid transactions into the Ledger and generates an error report if needed. */
    @PostMapping("/sessions/{sessionId}/commit")
    @MutationAction("import.csv.commit")
    public ResponseEntity<CsvCommitResponse> commitImport(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID sessionId) {

        CommitResult result = commandService.commitImport(principal.id(), sessionId);

        return ResponseEntity.ok(
                new CsvCommitResponse(
                        result.sessionId(),
                        result.importedCount(),
                        result.errorCount(),
                        result.filteredCount(),
                        result.duplicateCount(),
                        result.errorReportAvailable()));
    }

    /** Retrieves full session details for reviewing a pending or committed import. */
    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<CsvImportSessionResponse> getSession(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID sessionId) {

        return queryService
                .getSession(principal.id(), sessionId)
                .map(
                        session -> {
                            Map<String, Object> metadata =
                                    commandService.inspectSessionMetadata(session);
                            return ResponseEntity.ok(
                                    CsvImportSessionResponse.fromDomain(session, metadata));
                        })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Streams the error report CSV containing isolated invalid rows. */
    @GetMapping(value = "/sessions/{sessionId}/error-report", produces = "text/csv")
    @ApiResponse(
            responseCode = "200",
            content =
                    @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<StreamingResponseBody> downloadErrorReport(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID sessionId)
            throws IOException {

        ErrorReportDownloadResult download =
                queryService.downloadErrorReport(principal.id(), sessionId);

        StreamingResponseBody body =
                outputStream -> {
                    try (InputStream is = download.inputStream()) {
                        is.transferTo(outputStream);
                    }
                };

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + download.filename() + "\"")
                .contentType(MediaType.parseMediaType(download.mediaType()))
                .contentLength(download.fileSizeBytes())
                .body(body);
    }

    /** Lists the user's recent CSV import sessions. */
    @GetMapping("/history")
    public ResponseEntity<CsvImportHistoryListResponse> listHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "15") int limit) {

        List<CsvImportSessionResponse> history =
                queryService.listHistory(principal.id(), limit).stream()
                        .map(CsvImportSessionResponse::fromDomain)
                        .toList();

        return ResponseEntity.ok(new CsvImportHistoryListResponse(history));
    }
}
