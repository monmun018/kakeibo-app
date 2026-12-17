package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;
import kakeibo.api.contract.mailimport.MailImportDtos.BulkCandidateOutcomeResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.BulkCandidateRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.BulkCandidateResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.CandidateActionRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.CandidateActionResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.CandidatePageResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.CandidateResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.CandidateReviewRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.ConnectionResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.CreateRunRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.CreateRunResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.RunHistoryResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.RunResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.SuggestCategoriesRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.SuggestCategoriesResponse;
import kakeibo.api.contract.mailimport.MailImportDtos.UpdateDefaultAccountRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.VerificationCheckResponse;
import kakeibo.contexts.imports.mail.application.MailCandidateCommandService;
import kakeibo.contexts.imports.mail.application.MailCategorySuggestionService;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.MailImportQueryService;
import kakeibo.contexts.imports.mail.application.MailRunCommandService;
import kakeibo.contexts.imports.mail.application.port.CandidateCursor;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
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

/** Authenticated API for a user's Mail Import connection, runs and candidate review queue. */
@RestController
@RequestMapping("/mail-import")
public class MailImportController {
    private static final int MAX_RUN_PAGE_SIZE = 100;
    private static final int MAX_CANDIDATE_LIMIT = 50;
    private final MailConnectionCommandService connections;
    private final MailRunCommandService runs;
    private final MailCandidateCommandService candidates;
    private final MailImportQueryService queries;
    private final MailCategorySuggestionService categorySuggestions;

    @Autowired
    public MailImportController(
            MailConnectionCommandService connections,
            MailRunCommandService runs,
            MailCandidateCommandService candidates,
            MailImportQueryService queries,
            MailCategorySuggestionService categorySuggestions) {
        this.connections = connections;
        this.runs = runs;
        this.candidates = candidates;
        this.queries = queries;
        this.categorySuggestions = categorySuggestions;
    }

    /**
     * Convenience constructor for direct unit tests that exercise non-AI endpoints; leaves
     * {@code categorySuggestions} unset so {@code suggestCategories} is unavailable.
     */
    public MailImportController(
            MailConnectionCommandService connections,
            MailRunCommandService runs,
            MailCandidateCommandService candidates,
            MailImportQueryService queries) {
        this(connections, runs, candidates, queries, null);
    }

    @GetMapping("/connection")
    public ResponseEntity<ConnectionResponse> connection(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(connectionResponse(connections.createOrGet(principal.id())));
    }

    @PostMapping("/connection")
    @MutationAction("mail-import.connection.create")
    public ResponseEntity<ConnectionResponse> createConnection(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(connectionResponse(connections.createOrGet(principal.id())));
    }

    @PatchMapping("/connection/default-account")
    @MutationAction("mail-import.connection.default-account.update")
    public ResponseEntity<ConnectionResponse> updateDefaultAccount(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody UpdateDefaultAccountRequest request) {
        return ResponseEntity.ok(
                connectionResponse(connections.updateDefaultAccount(principal.id(), request.accountId())));
    }

    @PostMapping("/connection/verification/check")
    @MutationAction("mail-import.connection.check")
    public ResponseEntity<VerificationCheckResponse> check(
            @AuthenticationPrincipal UserPrincipal principal) {
        var result = connections.checkVerification(principal.id());
        return ResponseEntity.ok(
                new VerificationCheckResponse(result.sessionId(), result.status().name(), result.found()));
    }

    @PostMapping("/connection/setup-complete")
    @MutationAction("mail-import.connection.setup-complete")
    public ResponseEntity<Void> setupComplete(@AuthenticationPrincipal UserPrincipal principal) {
        connections.markSetupComplete(principal.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/connection/rotate")
    @MutationAction("mail-import.connection.rotate")
    public ResponseEntity<ConnectionResponse> rotate(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(connectionResponse(connections.rotate(principal.id())));
    }

    @PostMapping("/runs")
    @MutationAction("mail-import.runs.create")
    public ResponseEntity<CreateRunResponse> createRun(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateRunRequest request) {
        var result = runs.createOrReuseRun(principal.id(), MailImportRange.fromWire(request.range()));
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new CreateRunResponse(result.runId(), result.reused()));
    }

    @GetMapping("/runs/{runId}")
    public RunResponse run(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID runId) {
        return queries
                .findRun(principal.id(), runId)
                .map(this::runResponse)
                .orElseThrow(this::notFound);
    }

    @GetMapping("/runs")
    public RunHistoryResponse runs(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > MAX_RUN_PAGE_SIZE)
            throw new IllegalArgumentException("Invalid run page");
        return new RunHistoryResponse(
                queries.findRuns(principal.id(), page, size).stream().map(this::runResponse).toList(),
                page,
                size);
    }

    @GetMapping("/candidates")
    public CandidatePageResponse listCandidates(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "PENDING_REVIEW") String status,
            @RequestParam(defaultValue = "transactionDate,desc") String sort,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) String cursor) {
        if (limit < 1 || limit > MAX_CANDIDATE_LIMIT)
            throw new IllegalArgumentException("MAIL_IMPORT_LIMIT_EXCEEDED");
        var page =
                queries.findCandidates(principal.id(), status(status), cursor(cursor), limit, sort(sort));
        return new CandidatePageResponse(
                page.items().stream().map(this::candidateResponse).toList(),
                encode(page.nextCursor()),
                page.total());
    }

    @GetMapping("/candidates/{candidateId}")
    public CandidateResponse candidate(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID candidateId) {
        return queries
                .findCandidate(principal.id(), candidateId)
                .map(this::candidateResponse)
                .orElseThrow(this::notFound);
    }

    @PatchMapping("/candidates/{candidateId}")
    @MutationAction("mail-import.candidates.update")
    public CandidateActionResponse updateCandidate(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID candidateId,
            @Valid @RequestBody CandidateReviewRequest request) {
        return actionResponse(
                candidates.update(principal.id(), candidateId, request.expectedVersion(), update(request)));
    }

    @PostMapping("/candidates/{candidateId}/confirm")
    @MutationAction("mail-import.candidates.confirm")
    public CandidateActionResponse confirm(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID candidateId,
            @Valid @RequestBody CandidateReviewRequest request) {
        return actionResponse(
                candidates.confirm(
                        principal.id(), candidateId, request.expectedVersion(), update(request)));
    }

    @PostMapping("/candidates/{candidateId}/defer")
    @MutationAction("mail-import.candidates.defer")
    public CandidateActionResponse defer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID candidateId,
            @Valid @RequestBody CandidateActionRequest request) {
        return actionResponse(candidates.defer(principal.id(), candidateId, request.expectedVersion()));
    }

    @PostMapping("/candidates/{candidateId}/discard")
    @MutationAction("mail-import.candidates.discard")
    public CandidateActionResponse discard(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID candidateId,
            @Valid @RequestBody CandidateActionRequest request) {
        return actionResponse(
                candidates.discard(principal.id(), candidateId, request.expectedVersion()));
    }

    @PostMapping("/candidates/{candidateId}/reopen")
    @MutationAction("mail-import.candidates.reopen")
    public CandidateActionResponse reopen(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID candidateId,
            @Valid @RequestBody CandidateActionRequest request) {
        return actionResponse(
                candidates.reopen(principal.id(), candidateId, request.expectedVersion()));
    }

    @PostMapping("/candidates/bulk-confirm")
    @MutationAction("mail-import.candidates.bulk-confirm")
    public BulkCandidateResponse bulkConfirm(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody BulkCandidateRequest request) {
        requireBulkLimit(request);
        return bulkResponse(
                candidates.bulkConfirm(
                        principal.id(), actions(request), request.accountId(), request.categoryId()));
    }

    @PostMapping("/candidates/bulk-defer")
    @MutationAction("mail-import.candidates.bulk-defer")
    public BulkCandidateResponse bulkDefer(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody BulkCandidateRequest request) {
        requireBulkLimit(request);
        return bulkResponse(candidates.bulkDefer(principal.id(), actions(request)));
    }

    @PostMapping("/candidates/bulk-discard")
    @MutationAction("mail-import.candidates.bulk-discard")
    public BulkCandidateResponse bulkDiscard(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody BulkCandidateRequest request) {
        requireBulkLimit(request);
        return bulkResponse(candidates.bulkDiscard(principal.id(), actions(request)));
    }

    @PostMapping("/candidates/ai-suggest-categories")
    @MutationAction("mail-import.candidates.ai-suggest-categories")
    public SuggestCategoriesResponse suggestCategories(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SuggestCategoriesRequest request) {
        if (request.candidateIds() == null
                || request.candidateIds().isEmpty()
                || request.candidateIds().size() > MAX_CANDIDATE_LIMIT) {
            throw new IllegalArgumentException("MAIL_IMPORT_LIMIT_EXCEEDED");
        }
        var result = categorySuggestions.suggestCategories(principal.id(), request.candidateIds());
        return new SuggestCategoriesResponse(
                result.suggestedCount(),
                result.skippedLowConfidenceCount(),
                result.unchangedCount(),
                result.candidates().stream().map(this::candidateResponse).toList());
    }

    private void requireBulkLimit(BulkCandidateRequest request) {
        if (request.actions() == null
                || request.actions().isEmpty()
                || request.actions().size() > MAX_CANDIDATE_LIMIT)
            throw new IllegalArgumentException("MAIL_IMPORT_LIMIT_EXCEEDED");
    }

    private java.util.List<MailCandidateCommandService.BulkCandidateAction> actions(
            BulkCandidateRequest request) {
        return request.actions().stream()
                .map(
                        action ->
                                new MailCandidateCommandService.BulkCandidateAction(
                                        action.candidateId(),
                                        action.expectedVersion(),
                                        action.accountId(),
                                        action.categoryId()))
                .toList();
    }

    private BulkCandidateResponse bulkResponse(
            MailCandidateCommandService.BulkCandidateActionResult result) {
        return new BulkCandidateResponse(
                result.outcomes().stream()
                        .map(
                                outcome ->
                                        new BulkCandidateOutcomeResponse(
                                                outcome.candidateId(), outcome.status(), outcome.version()))
                        .toList());
    }

    private CandidateReviewUpdate update(CandidateReviewRequest request) {
        return new CandidateReviewUpdate(
                request.amount(),
                request.transactionDate(),
                request.merchant(),
                request.accountId(),
                request.categoryId(),
                request.note());
    }

    private CandidateActionResponse actionResponse(
            MailCandidateCommandService.CandidateActionResult result) {
        return new CandidateActionResponse(result.candidateId(), result.status(), result.version());
    }

    private ConnectionResponse connectionResponse(
            kakeibo.contexts.imports.mail.application.port.ConnectionView view) {
        return new ConnectionResponse(
                view.connectionId(),
                view.forwardingAddress(),
                view.status().name(),
                view.defaultAccountId());
    }

    private RunResponse runResponse(
            kakeibo.contexts.imports.mail.application.MailRunQueryRepository.RunView view) {
        return new RunResponse(
                view.id(),
                view.range(),
                view.status(),
                view.attemptCount(),
                view.createdAt(),
                view.updatedAt());
    }

    private CandidateResponse candidateResponse(CandidateView view) {
        return new CandidateResponse(
                view.id(),
                view.status().name(),
                view.version(),
                view.amount(),
                view.transactionDate(),
                view.merchant(),
                view.accountId(),
                view.categoryId(),
                view.note(),
                view.categorySuggestionSource(),
                view.categorySuggestionConfidence());
    }

    private CandidateStatus status(String value) {
        try {
            return CandidateStatus.valueOf(value);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid candidate status");
        }
    }

    private CandidateSort sort(String value) {
        return switch (value) {
            case "transactionDate,desc" -> CandidateSort.TRANSACTION_DATE_DESC;
            case "transactionDate,asc" -> CandidateSort.TRANSACTION_DATE_ASC;
            default -> throw new IllegalArgumentException("Invalid candidate sort");
        };
    }

    private static final int EXPECTED_CURSOR_FIELD_COUNT = 3;

    private CandidateCursor cursor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            String[] values =
                    new String(Base64.getUrlDecoder().decode(raw), StandardCharsets.UTF_8)
                            .split("\\|", -1);
            if (values.length != EXPECTED_CURSOR_FIELD_COUNT) {
                throw new IllegalArgumentException();
            }
            String transactionDateValue = values[0];
            String createdAtValue = values[1];
            String candidateIdValue = values[2];
            return new CandidateCursor(
                    LocalDate.parse(transactionDateValue),
                    OffsetDateTime.parse(createdAtValue),
                    UUID.fromString(candidateIdValue));
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid candidate cursor");
        }
    }

    private String encode(CandidateCursor cursor) {
        if (cursor == null) {
            return null;
        }
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        (cursor.transactionDate() + "|" + cursor.createdAt() + "|" + cursor.id())
                                .getBytes(StandardCharsets.UTF_8));
    }

    private NotFoundException notFound() {
        return new NotFoundException("Mail import resource not found");
    }
}
