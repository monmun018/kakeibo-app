package kakeibo.contexts.imports.mail.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** External AI boundary for calibrated single-select category suggestions over mail candidates. */
public interface MailCategorySuggestionPort {

    /**
     * Evaluates a batch of parsed candidates against the user's expense categories and optional
     * confirmed merchant history, returning calibrated suggestions keyed by candidate ID.
     *
     * <p>Candidates for which the classifier abstains (for example by choosing the catch-all option)
     * are omitted from the returned map. Configuration, transport, or protocol failures throw
     * {@link kakeibo.contexts.imports.mail.application.MailImportAiUnavailableException}.
     */
    Map<UUID, CategorySuggestion> suggestCategories(
            List<CandidateSummary> candidates,
            List<CategoryOption> categories,
            List<MerchantCategoryHint> historyHints);

    /** Parsed, non-PII transaction fields supplied to the classifier for one candidate. */
    record CandidateSummary(
            UUID id,
            String merchant,
            BigDecimal amount,
            String currency,
            LocalDate transactionDate,
            String paymentMethod,
            String note) {}

    /** User expense category presented as a selectable option. */
    record CategoryOption(UUID id, String label) {}

    /** Historical confirmed merchant-to-category preference for the same user. */
    record MerchantCategoryHint(String merchant, UUID categoryId, long matchCount) {}

    /**
     * Calibrated category choice returned by the classifier, where {@code confidence} is a
     * probability in {@code [0.0, 1.0]} for the chosen category.
     */
    record CategorySuggestion(UUID categoryId, double confidence) {}
}
