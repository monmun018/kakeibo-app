package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository.CategorySnapshot;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository.CurrencySnapshot;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MonthlySummaryQueryServiceTest {

    @Mock private MonthlySnapshotCommandService monthlySnapshotCommandService;
    @Mock private ReportingQueryRepository reportingQueryRepository;
    @Mock private ReportingCategoryQuery reportingCategoryQuery;
    @Mock private FxConversionService fxConversionService;
    @Mock private IdentityUserDirectory identityUserDirectory;

    @InjectMocks private MonthlySummaryQueryService monthlySummaryQueryService;

    @Test
    void monthlySummary_prefersSnapshotsWhenAvailable() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);

        CurrencySnapshot currency =
                new CurrencySnapshot("JPY", new BigDecimal("1200"), new BigDecimal("200"));
        CategorySnapshot expense =
                new CategorySnapshot(
                        "JPY", UUID.randomUUID(), "An uong", "expense", new BigDecimal("-200"));
        CategorySnapshot income =
                new CategorySnapshot("JPY", UUID.randomUUID(), "Luong", "income", new BigDecimal("1200"));

        when(monthlySnapshotCommandService.currencySnapshots(userId, month))
                .thenReturn(List.of(currency));
        when(monthlySnapshotCommandService.categorySnapshots(userId, month))
                .thenReturn(List.of(expense, income));
        stubBaseCurrency(userId);

        MonthlySummaryResult response = monthlySummaryQueryService.monthlySummary(userId, month);

        assertThat(response.summaries()).hasSize(1);
        assertThat(response.summaries().getFirst().incomeTotal()).isEqualByComparingTo("1200");
        assertThat(response.summaries().getFirst().expenseTotal()).isEqualByComparingTo("200");
        assertThat(response.summaries().getFirst().balance()).isEqualByComparingTo("1000");
        assertThat(response.summaries().getFirst().byCategory()).hasSize(2);

        verify(reportingQueryRepository, never())
                .findForMonth(userId, month.atDay(1), month.atEndOfMonth());
    }

    @Test
    void monthlySummary_fallsBackToReadModelWhenSnapshotsMissing() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);

        ReportingQueryRepository.ReportingTransactionRow income =
                new ReportingQueryRepository.ReportingTransactionRow(
                        null, "income", new BigDecimal("300"), Currency.JPY, LocalDate.of(2026, 3, 1));

        ReportingQueryRepository.ReportingTransactionRow expense =
                new ReportingQueryRepository.ReportingTransactionRow(
                        null, "expense", new BigDecimal("-100"), Currency.JPY, LocalDate.of(2026, 3, 2));

        when(monthlySnapshotCommandService.currencySnapshots(userId, month)).thenReturn(List.of());
        when(reportingQueryRepository.findForMonth(userId, month.atDay(1), month.atEndOfMonth()))
                .thenReturn(List.of(income, expense));
        when(reportingCategoryQuery.listByUser(userId)).thenReturn(List.of());
        stubBaseCurrency(userId);

        MonthlySummaryResult response = monthlySummaryQueryService.monthlySummary(userId, month);

        assertThat(response.summaries()).hasSize(1);
        assertThat(response.summaries().getFirst().incomeTotal()).isEqualByComparingTo("300");
        assertThat(response.summaries().getFirst().expenseTotal()).isEqualByComparingTo("100");
        assertThat(response.summaries().getFirst().balance()).isEqualByComparingTo("200");

        verify(monthlySnapshotCommandService, never()).categorySnapshots(userId, month);
    }

    @Test
    void monthlySummary_aggregatesMultiCurrencyCategoriesInBaseCurrencyAndExcludesIncome() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);
        UUID foodId = UUID.randomUUID();
        UUID rentId = UUID.randomUUID();
        UUID salaryId = UUID.randomUUID();

        CurrencySnapshot jpySnapshot =
                new CurrencySnapshot("JPY", new BigDecimal("10000"), new BigDecimal("5000"));
        CurrencySnapshot vndSnapshot =
                new CurrencySnapshot("VND", BigDecimal.ZERO, new BigDecimal("600000"));

        CategorySnapshot jpyFood =
                new CategorySnapshot("JPY", foodId, "Food Old Name", "expense", new BigDecimal("-2000"));
        CategorySnapshot jpyRent =
                new CategorySnapshot("JPY", rentId, "Rent Old Name", "expense", new BigDecimal("-3000"));
        CategorySnapshot jpySalary =
                new CategorySnapshot("JPY", salaryId, "Salary", "income", new BigDecimal("10000"));
        CategorySnapshot vndFood =
                new CategorySnapshot("VND", foodId, "Food Old Name", "expense", new BigDecimal("-600000"));

        when(monthlySnapshotCommandService.currencySnapshots(userId, month))
                .thenReturn(List.of(jpySnapshot, vndSnapshot));
        when(monthlySnapshotCommandService.categorySnapshots(userId, month))
                .thenReturn(List.of(jpyFood, jpyRent, jpySalary, vndFood));

        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.empty());
        when(fxConversionService.baseCurrency()).thenReturn("JPY");
        when(fxConversionService.convert(new BigDecimal("10000"), "JPY", "JPY"))
                .thenReturn(new BigDecimal("10000"));
        when(fxConversionService.convert(new BigDecimal("5000"), "JPY", "JPY"))
                .thenReturn(new BigDecimal("5000"));
        when(fxConversionService.convert(new BigDecimal("2000"), "JPY", "JPY"))
                .thenReturn(new BigDecimal("2000"));
        when(fxConversionService.convert(new BigDecimal("3000"), "JPY", "JPY"))
                .thenReturn(new BigDecimal("3000"));
        when(fxConversionService.convert(BigDecimal.ZERO, "VND", "JPY")).thenReturn(BigDecimal.ZERO);
        when(fxConversionService.convert(new BigDecimal("600000"), "VND", "JPY"))
                .thenReturn(new BigDecimal("3000"));

        when(reportingCategoryQuery.listByUser(userId))
                .thenReturn(
                        List.of(
                                new ReportingCategoryQuery.CategoryView(foodId, "Food", "expense", "#22c55e"),
                                new ReportingCategoryQuery.CategoryView(rentId, "Rent", "expense", null),
                                new ReportingCategoryQuery.CategoryView(salaryId, "Salary", "income", "#3b82f6")));

        MonthlySummaryResult response = monthlySummaryQueryService.monthlySummary(userId, month);

        assertThat(response.categoryRankingInBase())
                .extracting(
                        BaseCategorySummaryResult::categoryId,
                        BaseCategorySummaryResult::categoryName,
                        BaseCategorySummaryResult::color,
                        BaseCategorySummaryResult::totalInBase)
                .containsExactly(
                        tuple(foodId, "Food", "#22c55e", new BigDecimal("5000")),
                        tuple(rentId, "Rent", "#94a3b8", new BigDecimal("3000")));

        assertThat(response.categoryRankingInBase().getFirst().share())
                .isEqualByComparingTo(new BigDecimal("0.625"));
        assertThat(response.categoryRankingInBase().get(1).share())
                .isEqualByComparingTo(new BigDecimal("0.375"));
    }

    @Test
    void monthlySummary_limitsRankingToTopFiveAndUsesDeterministicNameTieBreak() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);
        UUID catA = UUID.randomUUID();
        UUID catB = UUID.randomUUID();
        UUID catC = UUID.randomUUID();
        UUID catD = UUID.randomUUID();
        UUID catE = UUID.randomUUID();
        UUID catF = UUID.randomUUID();

        CurrencySnapshot currency =
                new CurrencySnapshot("JPY", BigDecimal.ZERO, new BigDecimal("17000"));
        CategorySnapshot snapA =
                new CategorySnapshot("JPY", catA, "Cat A", "expense", new BigDecimal("-5000"));
        CategorySnapshot snapB =
                new CategorySnapshot("JPY", catB, "Cat B", "expense", new BigDecimal("-4000"));
        CategorySnapshot snapC =
                new CategorySnapshot("JPY", catC, "Cat C", "expense", new BigDecimal("-3000"));
        CategorySnapshot snapD =
                new CategorySnapshot("JPY", catD, "Dining", "expense", new BigDecimal("-2000"));
        CategorySnapshot snapE =
                new CategorySnapshot("JPY", catE, "Apparel", "expense", new BigDecimal("-2000"));
        CategorySnapshot snapF =
                new CategorySnapshot("JPY", catF, "Cat F", "expense", new BigDecimal("-1000"));

        when(monthlySnapshotCommandService.currencySnapshots(userId, month))
                .thenReturn(List.of(currency));
        when(monthlySnapshotCommandService.categorySnapshots(userId, month))
                .thenReturn(List.of(snapA, snapB, snapC, snapD, snapE, snapF));
        stubBaseCurrency(userId);

        when(reportingCategoryQuery.listByUser(userId))
                .thenReturn(
                        List.of(
                                new ReportingCategoryQuery.CategoryView(catA, "Alpha", "expense", "#111111"),
                                new ReportingCategoryQuery.CategoryView(catB, "Bravo", "expense", "#222222"),
                                new ReportingCategoryQuery.CategoryView(catC, "Charlie", "expense", "#333333"),
                                new ReportingCategoryQuery.CategoryView(catD, "Dining", "expense", "#444444"),
                                new ReportingCategoryQuery.CategoryView(catE, "Apparel", "expense", "#555555"),
                                new ReportingCategoryQuery.CategoryView(catF, "Foxtrot", "expense", "#666666")));

        MonthlySummaryResult response = monthlySummaryQueryService.monthlySummary(userId, month);

        assertThat(response.categoryRankingInBase())
                .hasSize(5)
                .extracting(BaseCategorySummaryResult::categoryId, BaseCategorySummaryResult::categoryName)
                .containsExactly(
                        tuple(catA, "Alpha"),
                        tuple(catB, "Bravo"),
                        tuple(catC, "Charlie"),
                        tuple(catE, "Apparel"),
                        tuple(catD, "Dining"));
    }

    @Test
    void monthlySummary_handlesEmptyCategoriesAndZeroExpenseSafely() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);

        when(monthlySnapshotCommandService.currencySnapshots(userId, month)).thenReturn(List.of());
        when(reportingQueryRepository.findForMonth(userId, month.atDay(1), month.atEndOfMonth()))
                .thenReturn(List.of());
        when(reportingCategoryQuery.listByUser(userId)).thenReturn(List.of());
        stubBaseCurrency(userId);

        MonthlySummaryResult response = monthlySummaryQueryService.monthlySummary(userId, month);

        assertThat(response.summaries()).isEmpty();
        assertThat(response.totalIncomeInBase()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totalExpenseInBase()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.categoryRankingInBase()).isEmpty();
    }

    @Test
    void monthlySummary_readModelFallbackPopulatesCategoryRankingInBase() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);
        UUID foodId = UUID.randomUUID();
        UUID rentId = UUID.randomUUID();
        UUID salaryId = UUID.randomUUID();

        ReportingQueryRepository.ReportingTransactionRow txIncome =
                new ReportingQueryRepository.ReportingTransactionRow(
                        salaryId, "income", new BigDecimal("10000"), Currency.JPY, LocalDate.of(2026, 3, 1));
        ReportingQueryRepository.ReportingTransactionRow txExpenseFood =
                new ReportingQueryRepository.ReportingTransactionRow(
                        foodId, "expense", new BigDecimal("-3000"), Currency.JPY, LocalDate.of(2026, 3, 2));
        ReportingQueryRepository.ReportingTransactionRow txExpenseRent =
                new ReportingQueryRepository.ReportingTransactionRow(
                        rentId, "expense", new BigDecimal("-2000"), Currency.JPY, LocalDate.of(2026, 3, 3));

        when(monthlySnapshotCommandService.currencySnapshots(userId, month)).thenReturn(List.of());
        when(reportingQueryRepository.findForMonth(userId, month.atDay(1), month.atEndOfMonth()))
                .thenReturn(List.of(txIncome, txExpenseFood, txExpenseRent));
        when(reportingCategoryQuery.listByUser(userId))
                .thenReturn(
                        List.of(
                                new ReportingCategoryQuery.CategoryView(foodId, "Food", "expense", "#22c55e"),
                                new ReportingCategoryQuery.CategoryView(rentId, "Rent", "expense", null),
                                new ReportingCategoryQuery.CategoryView(salaryId, "Salary", "income", "#3b82f6")));
        stubBaseCurrency(userId);

        MonthlySummaryResult response = monthlySummaryQueryService.monthlySummary(userId, month);

        assertThat(response.categoryRankingInBase())
                .extracting(
                        BaseCategorySummaryResult::categoryId,
                        BaseCategorySummaryResult::categoryName,
                        BaseCategorySummaryResult::color,
                        BaseCategorySummaryResult::totalInBase)
                .containsExactly(
                        tuple(foodId, "Food", "#22c55e", new BigDecimal("3000")),
                        tuple(rentId, "Rent", "#94a3b8", new BigDecimal("2000")));

        assertThat(response.categoryRankingInBase().getFirst().share())
                .isEqualByComparingTo(new BigDecimal("0.6000"));
        assertThat(response.categoryRankingInBase().get(1).share())
                .isEqualByComparingTo(new BigDecimal("0.4000"));
    }

    private void stubBaseCurrency(UUID userId) {
        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.empty());
        when(fxConversionService.baseCurrency()).thenReturn("JPY");
        lenient()
                .when(fxConversionService.convert(any(BigDecimal.class), eq("JPY"), eq("JPY")))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }
}
