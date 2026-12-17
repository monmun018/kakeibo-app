package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCategorySuggestionRepository.CandidateForSuggestion;
import kakeibo.contexts.imports.mail.application.MailCategorySuggestionService.SuggestCategoriesResult;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CategoryOption;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CategorySuggestion;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.MerchantCategoryHint;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.platform.config.MailImportProperties;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Unit tests for MailCategorySuggestionService filtering, thresholding, and persistence guards. */
class MailCategorySuggestionServiceTest {
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-11-20T00:00:00Z"), ZoneOffset.UTC);

    @Test
    @SuppressWarnings("unchecked")
    void appliesOnlyHighConfidenceSuggestionsToUncategorizedReviewableCandidates() {
        MailCategorySuggestionRepository repository = mock(MailCategorySuggestionRepository.class);
        CategoryQueryService categoryQueries = mock(CategoryQueryService.class);
        MailCategorySuggestionPort suggester = mock(MailCategorySuggestionPort.class);
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(true);
        properties.getAiCategorization().setConfidenceThreshold(0.70d);

        UUID userId = UUID.randomUUID();
        UUID parentFoodId = UUID.randomUUID();
        UUID cafeCategoryId = UUID.randomUUID();
        UUID incomeCategoryId = UUID.randomUUID();
        UUID highConfCandidate = UUID.randomUUID();
        UUID lowConfCandidate = UUID.randomUUID();
        UUID alreadyCategorizedCandidate = UUID.randomUUID();

        when(categoryQueries.listByUser(new ListCategoriesQuery(userId)))
                .thenReturn(
                        List.of(
                                new CategoryResult(
                                        parentFoodId, userId, "Food", CategoryType.EXPENSE, null, 1, "utensils", "#f00"),
                                new CategoryResult(
                                        cafeCategoryId,
                                        userId,
                                        "Cafe",
                                        CategoryType.EXPENSE,
                                        parentFoodId,
                                        2,
                                        "coffee",
                                        "#0f0"),
                                new CategoryResult(
                                        incomeCategoryId,
                                        userId,
                                        "Salary",
                                        CategoryType.INCOME,
                                        null,
                                        3,
                                        "wallet",
                                        "#00f")));

        when(repository.findCandidatesForSuggestion(
                        userId, List.of(highConfCandidate, lowConfCandidate, alreadyCategorizedCandidate)))
                .thenReturn(
                        List.of(
                                new CandidateForSuggestion(
                                        highConfCandidate,
                                        "PENDING_REVIEW",
                                        null,
                                        "Sample Cafe",
                                        new BigDecimal("520"),
                                        "JPY",
                                        LocalDate.of(2026, 11, 18),
                                        "iD",
                                        null),
                                new CandidateForSuggestion(
                                        lowConfCandidate,
                                        "DEFERRED",
                                        null,
                                        "Unknown Store",
                                        new BigDecimal("1980"),
                                        "JPY",
                                        LocalDate.of(2026, 11, 19),
                                        "Mastercard",
                                        null),
                                new CandidateForSuggestion(
                                        alreadyCategorizedCandidate,
                                        "PENDING_REVIEW",
                                        parentFoodId,
                                        "Manual Mart",
                                        new BigDecimal("880"),
                                        "JPY",
                                        LocalDate.of(2026, 11, 19),
                                        "iD",
                                        null)));

        List<MerchantCategoryHint> hints = List.of(new MerchantCategoryHint("Sample Cafe", cafeCategoryId, 4));
        when(repository.findTopConfirmedMerchantCategoryHints(userId, 40)).thenReturn(hints);
        when(suggester.suggestCategories(any(), any(), eq(hints)))
                .thenReturn(
                        Map.of(
                                highConfCandidate, new CategorySuggestion(cafeCategoryId, 0.92d),
                                lowConfCandidate, new CategorySuggestion(parentFoodId, 0.55d)));

        CandidateView updatedView =
                new CandidateView(
                        highConfCandidate,
                        CandidateStatus.PENDING_REVIEW,
                        1L,
                        new BigDecimal("520"),
                        LocalDate.of(2026, 11, 18),
                        "Sample Cafe",
                        null,
                        cafeCategoryId,
                        null,
                        MailCategorySuggestionService.SOURCE_GEMINI_DECISION,
                        0.92d);
        when(repository.applySuggestionIfUncategorized(
                        eq(userId),
                        eq(highConfCandidate),
                        eq(cafeCategoryId),
                        eq(MailCategorySuggestionService.SOURCE_GEMINI_DECISION),
                        eq(0.92d),
                        any()))
                .thenReturn(Optional.of(updatedView));

        MailCategorySuggestionService service =
                new MailCategorySuggestionService(
                        repository, categoryQueries, suggester, properties, FIXED_CLOCK);

        SuggestCategoriesResult result =
                service.suggestCategories(
                        userId, List.of(highConfCandidate, lowConfCandidate, alreadyCategorizedCandidate));

        assertThat(result.suggestedCount()).isEqualTo(1);
        assertThat(result.skippedLowConfidenceCount()).isEqualTo(1);
        assertThat(result.unchangedCount()).isEqualTo(1);
        assertThat(result.candidates()).containsExactly(updatedView);

        ArgumentCaptor<List<CategoryOption>> optionsCaptor = ArgumentCaptor.forClass(List.class);
        verify(suggester).suggestCategories(any(), optionsCaptor.capture(), eq(hints));
        assertThat(optionsCaptor.getValue())
                .extracting(CategoryOption::label)
                .containsExactly("Food", "Food > Cafe");
        verify(repository, never())
                .applySuggestionIfUncategorized(
                        eq(userId), eq(lowConfCandidate), any(), any(), anyDouble(), any());
    }

    @Test
    void rejectsWhenMailImportFeatureIsDisabled() {
        MailCategorySuggestionRepository repository = mock(MailCategorySuggestionRepository.class);
        CategoryQueryService categoryQueries = mock(CategoryQueryService.class);
        MailCategorySuggestionPort suggester = mock(MailCategorySuggestionPort.class);
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(false);

        MailCategorySuggestionService service =
                new MailCategorySuggestionService(
                        repository, categoryQueries, suggester, properties, FIXED_CLOCK);

        assertThatThrownBy(() -> service.suggestCategories(UUID.randomUUID(), List.of(UUID.randomUUID())))
                .isInstanceOf(MailImportFeatureDisabledException.class);
        verify(repository, never()).findTopConfirmedMerchantCategoryHints(any(), anyInt());
    }
}
