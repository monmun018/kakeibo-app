package kakeibo.contexts.imports.mail.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.MerchantCategoryHint;

/** Persistence boundary for reading AI suggestion inputs and applying suggestions safely. */
public interface MailCategorySuggestionRepository {

    /** Loads user-owned candidates matching the requested IDs. */
    List<CandidateForSuggestion> findCandidatesForSuggestion(UUID userId, List<UUID> candidateIds);

    /** Loads the user's most frequent confirmed merchant-to-category pairs for prompt context. */
    List<MerchantCategoryHint> findTopConfirmedMerchantCategoryHints(UUID userId, int limit);

    /**
     * Persists an AI-suggested category only when the candidate is still reviewable and
     * uncategorized, preventing overwrites of concurrent manual edits.
     */
    Optional<CandidateView> applySuggestionIfUncategorized(
            UUID userId,
            UUID candidateId,
            UUID categoryId,
            String source,
            double confidence,
            OffsetDateTime updatedAt);

    /** Snapshot of candidate fields needed to decide eligibility and build the classifier input. */
    record CandidateForSuggestion(
            UUID id,
            String status,
            UUID categoryId,
            String merchant,
            BigDecimal amount,
            String currency,
            LocalDate transactionDate,
            String paymentMethod,
            String note) {}
}
