package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.export.BackupDtos.CommitRestoreRequest;
import kakeibo.api.contract.export.BackupDtos.RestoreCommitResponse;
import kakeibo.api.contract.export.BackupDtos.RestorePreviewResponse;
import kakeibo.api.contract.export.BackupDtos.RestoreSessionDto;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestorePreviewResult;
import kakeibo.contexts.dataportability.backup.application.RestoreQueryService;
import kakeibo.contexts.dataportability.backup.application.RestoreQueryService.RestoreSessionSummary;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.observability.RequestCorrelationFilter;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.platform.security.UserPrincipal;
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
import org.springframework.web.multipart.MultipartFile;

/**
 * Exposes REST endpoints for uploading backup archives, previewing manifests, and restoring data.
 */
@RestController
@RequestMapping("/restore")
public class RestoreController {

    private final RestoreCommandService restoreCommandService;
    private final RestoreQueryService restoreQueryService;

    /** Constructs the restore REST delivery boundary. */
    public RestoreController(
            RestoreCommandService restoreCommandService, RestoreQueryService restoreQueryService) {
        this.restoreCommandService = restoreCommandService;
        this.restoreQueryService = restoreQueryService;
    }

    /**
     * Uploads and validates a full backup ZIP archive, returning manifest entity counts for preview.
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @MutationAction("restore.upload")
    public ResponseEntity<RestorePreviewResponse> uploadBackupArchive(
            @AuthenticationPrincipal UserPrincipal principal, @RequestParam("file") MultipartFile file)
            throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Upload file cannot be empty");
        }

        RestorePreviewResult result =
                restoreCommandService.uploadAndPreview(
                        principal.id(), file.getOriginalFilename(), file.getBytes());

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        new RestorePreviewResponse(
                                result.sessionId(),
                                result.schemaVersion(),
                                result.appVersion(),
                                result.exportedAt(),
                                result.accountCount(),
                                result.categoryCount(),
                                result.transactionCount(),
                                result.budgetCount(),
                                result.checksumSha256()));
    }

    /** Executes database restoration for the validated session after step-up verification. */
    @PostMapping("/sessions/{sessionId}/commit")
    @MutationAction("restore.commit")
    public ResponseEntity<RestoreCommitResponse> commitRestore(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID sessionId,
            @Valid @RequestBody CommitRestoreRequest request,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest) {

        RestoreCommitResult result =
                restoreCommandService.commitRestore(
                        principal.id(),
                        principal.familyId(),
                        sessionId,
                        request.strategy(),
                        reauthProof,
                        correlationId(servletRequest));

        return ResponseEntity.ok(
                new RestoreCommitResponse(
                        result.accountsRestored(),
                        result.categoriesRestored(),
                        result.transactionsRestored(),
                        result.budgetsRestored()));
    }

    /** Retrieves details and status of a specific restore session. */
    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<RestoreSessionDto> getSession(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID sessionId) {

        return restoreQueryService
                .getSession(principal.id(), sessionId)
                .map(this::toDto)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Lists past restore sessions for the authenticated user. */
    @GetMapping("/history")
    public ResponseEntity<List<RestoreSessionDto>> listHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "10") int limit) {

        List<RestoreSessionDto> dtos =
                restoreQueryService.listHistory(principal.id(), limit).stream().map(this::toDto).toList();

        return ResponseEntity.ok(dtos);
    }

    private String correlationId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }

    private RestoreSessionDto toDto(RestoreSessionSummary s) {
        return new RestoreSessionDto(
                s.id(),
                s.strategy(),
                s.status(),
                s.manifestJson(),
                s.previewJson(),
                s.errorMessage(),
                s.createdAt(),
                s.completedAt());
    }
}
