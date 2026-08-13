package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

  private void stubBaseCurrency(UUID userId) {
    when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.empty());
    when(fxConversionService.baseCurrency()).thenReturn("JPY");
    when(fxConversionService.convert(any(BigDecimal.class), eq("JPY"), eq("JPY")))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }
}
