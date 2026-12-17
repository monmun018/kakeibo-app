package kakeibo.api.contract.mailimport;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** HTTP contracts for the deliberately small Mail Import API boundary. */
public final class MailImportDtos {
    private MailImportDtos() {}

    /** Requests a bounded historical import run. */
    public record CreateRunRequest(@NotBlank String range) {}

    /** Reports the accepted or reused import run. */
    public record CreateRunResponse(UUID runId, boolean reused) {}

    /** Describes one import run in a history response. */
    public record RunResponse(
            UUID id,
            String range,
            String status,
            int attemptCount,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {}

    /** Pages a user's import-run history. */
    public record RunHistoryResponse(List<RunResponse> items, int page, int size) {}

    /** Describes a user's import connection without exposing provider credentials. */
    public record ConnectionResponse(
            UUID connectionId, String forwardingAddress, String status, UUID defaultAccountId) {

        /** Preserves convenience creation when default account is absent. */
        public ConnectionResponse(UUID connectionId, String forwardingAddress, String status) {
            this(connectionId, forwardingAddress, status, null);
        }
    }

    /** Sets or clears a user's default ledger account for Mail Import candidate review. */
    public record UpdateDefaultAccountRequest(UUID accountId) {}

    /** Reports the state of a provider verification check. */
    public record VerificationCheckResponse(UUID sessionId, String status, boolean ready) {}

    /** Carries the safe local redirect path returned after provider setup. */
    public record RedirectPathResponse(@NotBlank String redirectPath) {}

    /** Fences a single candidate lifecycle action with its expected version. */
    public record CandidateActionRequest(@NotNull @PositiveOrZero Long expectedVersion) {}

    /** Carries editable review fields when updating or confirming an import candidate. */
    public record CandidateReviewRequest(
            @NotNull @PositiveOrZero Long expectedVersion,
            @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal amount,
            @NotNull LocalDate transactionDate,
            @NotBlank String merchant,
            @NotNull UUID accountId,
            UUID categoryId,
            String note) {}

    /** Describes one reviewable import candidate. */
    public record CandidateResponse(
            UUID id,
            String status,
            long version,
            BigDecimal amount,
            LocalDate transactionDate,
            String merchant,
            UUID accountId,
            UUID categoryId,
            String note,
            String categorySuggestionSource,
            Double categorySuggestionConfidence) {

        /** Preserves convenience creation when AI suggestion metadata is absent. */
        public CandidateResponse(
                UUID id,
                String status,
                long version,
                BigDecimal amount,
                LocalDate transactionDate,
                String merchant,
                UUID accountId,
                UUID categoryId,
                String note) {
            this(
                    id,
                    status,
                    version,
                    amount,
                    transactionDate,
                    merchant,
                    accountId,
                    categoryId,
                    note,
                    null,
                    null);
        }
    }

    /** Requests on-demand AI category suggestions for up to 50 reviewable candidates. */
    public record SuggestCategoriesRequest(
            @NotNull @Size(min = 1, max = 50) List<@NotNull UUID> candidateIds) {}

    /** Summarizes and returns candidates updated by an on-demand AI suggestion pass. */
    public record SuggestCategoriesResponse(
            int suggestedCount,
            int skippedLowConfidenceCount,
            int unchangedCount,
            List<CandidateResponse> candidates) {}

    /** Pages candidate projections using an opaque continuation cursor. */
    public record CandidatePageResponse(
            List<CandidateResponse> items, String nextCursor, long total) {}

    /** Reports the state and new version after a single candidate action. */
    public record CandidateActionResponse(UUID candidateId, String status, long version) {}

    /** Identifies one bulk candidate action and its optimistic-lock version. */
    public record BulkCandidateAction(
            @NotNull UUID candidateId,
            @NotNull @PositiveOrZero Long expectedVersion,
            UUID accountId,
            UUID categoryId) {
        public BulkCandidateAction(UUID candidateId, Long expectedVersion) {
            this(candidateId, expectedVersion, null, null);
        }
    }

    /** Bounds a bulk lifecycle request to explicit candidate/version pairs. */
    public record BulkCandidateRequest(
            @NotNull @Size(min = 1, max = 50) List<@Valid BulkCandidateAction> actions,
            UUID accountId,
            UUID categoryId) {
        public BulkCandidateRequest(List<@Valid BulkCandidateAction> actions) {
            this(actions, null, null);
        }
    }

    /** Returns ordered results for a partial-success bulk action. */
    public record BulkCandidateResponse(List<BulkCandidateOutcomeResponse> outcomes) {}

    /** Describes the outcome for one requested bulk candidate action. */
    public record BulkCandidateOutcomeResponse(UUID candidateId, String status, Long version) {}
}
