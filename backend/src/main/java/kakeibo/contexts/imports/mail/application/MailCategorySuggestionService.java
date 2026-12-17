package kakeibo.contexts.imports.mail.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import kakeibo.contexts.imports.mail.application.MailCategorySuggestionRepository.CandidateForSuggestion;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CandidateSummary;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CategoryOption;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CategorySuggestion;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.MerchantCategoryHint;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.platform.config.MailImportProperties;
import kakeibo.sharedkernel.domain.CategoryType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Orchestrates on-demand AI category pre-selection for uncategorized mail candidates. */
@Service
public class MailCategorySuggestionService {
    public static final String SOURCE_GEMINI_DECISION = "GEMINI_DECISION";
    private static final int MAX_BATCH_SIZE = 50;
    private static final Set<String> REVIEWABLE_STATUSES = Set.of("PENDING_REVIEW", "DEFERRED");

    private final MailCategorySuggestionRepository repository;
    private final CategoryQueryService categoryQueries;
    private final MailCategorySuggestionPort suggester;
    private final MailImportProperties properties;
    private final Clock clock;

    /** Creates the Spring-managed AI category suggestion service. */
    @Autowired
    public MailCategorySuggestionService(
            MailCategorySuggestionRepository repository,
            CategoryQueryService categoryQueries,
            MailCategorySuggestionPort suggester,
            MailImportProperties properties) {
        this(repository, categoryQueries, suggester, properties, Clock.systemUTC());
    }

    MailCategorySuggestionService(
            MailCategorySuggestionRepository repository,
            CategoryQueryService categoryQueries,
            MailCategorySuggestionPort suggester,
            MailImportProperties properties,
            Clock clock) {
        this.repository = repository;
        this.categoryQueries = categoryQueries;
        this.suggester = suggester;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Evaluates up to 50 requested candidates with Gemini Decisions API and persists suggestions
     * that meet the configured confidence threshold without overwriting manual categories.
     */
    public SuggestCategoriesResult suggestCategories(UUID userId, List<UUID> requestedIds) {
        if (!properties.isEnabled()) {
            throw new MailImportFeatureDisabledException();
        }
        if (requestedIds == null || requestedIds.isEmpty()) {
            return new SuggestCategoriesResult(0, 0, 0, List.of());
        }

        // Step 1: Deduplicate requested IDs preserving caller order up to the batch limit
        List<UUID> uniqueIds =
                new ArrayList<>(new LinkedHashSet<>(requestedIds)).stream()
                        .limit(MAX_BATCH_SIZE)
                        .toList();

        // Step 2: Load the user's expense categories and format hierarchical Parent > Child labels
        List<CategoryResult> expenseCategories =
                categoryQueries.listByUser(new ListCategoriesQuery(userId)).stream()
                        .filter(category -> category.type() == CategoryType.EXPENSE)
                        .toList();
        if (expenseCategories.isEmpty()) {
            return new SuggestCategoriesResult(0, 0, uniqueIds.size(), List.of());
        }
        Map<UUID, CategoryResult> categoryById =
                expenseCategories.stream()
                        .collect(Collectors.toMap(CategoryResult::id, Function.identity(), (a, b) -> a));
        List<CategoryOption> options =
                expenseCategories.stream()
                        .map(
                                category ->
                                        new CategoryOption(
                                                category.id(), formatCategoryLabel(category, categoryById)))
                        .toList();

        // Step 3: Filter to reviewable, currently uncategorized candidates owned by this user
        Map<UUID, CandidateForSuggestion> loadedById = new HashMap<>();
        for (CandidateForSuggestion candidate :
                repository.findCandidatesForSuggestion(userId, uniqueIds)) {
            loadedById.put(candidate.id(), candidate);
        }
        List<CandidateSummary> eligible = new ArrayList<>();
        int unchangedCount = 0;
        for (UUID id : uniqueIds) {
            CandidateForSuggestion candidate = loadedById.get(id);
            if (candidate == null
                    || !REVIEWABLE_STATUSES.contains(candidate.status())
                    || candidate.categoryId() != null) {
                unchangedCount++;
                continue;
            }
            eligible.add(
                    new CandidateSummary(
                            candidate.id(),
                            candidate.merchant(),
                            candidate.amount(),
                            candidate.currency(),
                            candidate.transactionDate(),
                            candidate.paymentMethod(),
                            candidate.note()));
        }
        if (eligible.isEmpty()) {
            return new SuggestCategoriesResult(0, 0, unchangedCount, List.of());
        }

        // Step 4: Load top confirmed merchant history and invoke Gemini Decisions API outside TX
        int maxHints = properties.getAiCategorization().getMaxHistoryHints();
        List<MerchantCategoryHint> historyHints =
                maxHints > 0
                        ? repository.findTopConfirmedMerchantCategoryHints(userId, maxHints)
                        : List.of();
        Map<UUID, CategorySuggestion> suggestions =
                suggester.suggestCategories(eligible, options, historyHints);

        // Step 5: Persist suggestions that pass the confidence threshold without overwriting edits
        double threshold = properties.getAiCategorization().getConfidenceThreshold();
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<CandidateView> updated = new ArrayList<>();
        int skippedSuggestionCount = 0;
        for (CandidateSummary candidate : eligible) {
            CategorySuggestion suggestion = suggestions.get(candidate.id());
            if (suggestion == null
                    || suggestion.categoryId() == null
                    || !categoryById.containsKey(suggestion.categoryId())
                    || suggestion.confidence() < threshold) {
                skippedSuggestionCount++;
                continue;
            }
            Optional<CandidateView> applied =
                    repository.applySuggestionIfUncategorized(
                            userId,
                            candidate.id(),
                            suggestion.categoryId(),
                            SOURCE_GEMINI_DECISION,
                            suggestion.confidence(),
                            now);
            if (applied.isPresent()) {
                updated.add(applied.get());
            } else {
                unchangedCount++;
            }
        }
        return new SuggestCategoriesResult(
                updated.size(), skippedSuggestionCount, unchangedCount, updated);
    }

    private static String formatCategoryLabel(
            CategoryResult category, Map<UUID, CategoryResult> categoryById) {
        if (category.parentId() != null) {
            CategoryResult parent = categoryById.get(category.parentId());
            if (parent != null) {
                return parent.name() + " > " + category.name();
            }
        }
        return category.name();
    }

    /**
     * Summarizes an on-demand AI category suggestion batch.
     *
     * @param suggestedCount candidates successfully updated with an AI category suggestion
     * @param skippedLowConfidenceCount eligible candidates left uncategorized because the classifier
     *     abstained, returned an unrecognized category, or scored below the confidence threshold
     * @param unchangedCount requested candidates that were not eligible (missing, non-reviewable,
     *     already categorized, or modified concurrently before conditional persistence)
     * @param candidates projections for only the candidates successfully updated in this pass
     */
    public record SuggestCategoriesResult(
            int suggestedCount,
            int skippedLowConfidenceCount,
            int unchangedCount,
            List<CandidateView> candidates) {}
}
