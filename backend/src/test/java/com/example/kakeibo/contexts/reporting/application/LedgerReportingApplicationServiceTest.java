package com.example.kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.reporting.application.port.MonthlySnapshotStorePort.CategorySnapshot;
import com.example.kakeibo.contexts.reporting.application.port.MonthlySnapshotStorePort.CurrencySnapshot;
import com.example.kakeibo.contexts.reporting.application.port.ReportingCategoryPort;
import com.example.kakeibo.contexts.reporting.application.port.ReportingReadPort;
import com.example.kakeibo.contexts.transactions.application.CalendarDayQueryHandler;
import com.example.kakeibo.contexts.transactions.application.CalendarMonthQueryHandler;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LedgerReportingApplicationServiceTest {

    @Mock
    private MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;
    @Mock
    private ReportingReadPort reportingReadPort;
    @Mock
    private ReportingCategoryPort reportingCategoryPort;
    @Mock
    private CalendarMonthQueryHandler calendarMonthQueryHandler;
    @Mock
    private CalendarDayQueryHandler calendarDayQueryHandler;

    @InjectMocks
    private LedgerReportingApplicationService ledgerReportingApplicationService;

    @Test
    void monthlySummary_prefersSnapshotsWhenAvailable() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);

        CurrencySnapshot currency = new CurrencySnapshot("JPY", new BigDecimal("1200"), new BigDecimal("200"));
        CategorySnapshot expense = new CategorySnapshot("JPY", UUID.randomUUID(), "An uong", "expense", new BigDecimal("-200"));
        CategorySnapshot income = new CategorySnapshot("JPY", UUID.randomUUID(), "Luong", "income", new BigDecimal("1200"));

        when(monthlyReportSnapshotService.currencySnapshots(userId, month)).thenReturn(List.of(currency));
        when(monthlyReportSnapshotService.categorySnapshots(userId, month)).thenReturn(List.of(expense, income));

        MonthlySummaryResult response = ledgerReportingApplicationService.monthlySummary(userId, month);

        assertThat(response.summaries()).hasSize(1);
        assertThat(response.summaries().getFirst().incomeTotal()).isEqualByComparingTo("1200");
        assertThat(response.summaries().getFirst().expenseTotal()).isEqualByComparingTo("200");
        assertThat(response.summaries().getFirst().balance()).isEqualByComparingTo("1000");
        assertThat(response.summaries().getFirst().byCategory()).hasSize(2);

        verify(reportingReadPort, never()).findForMonth(userId, month.atDay(1), month.atEndOfMonth());
    }

    @Test
    void monthlySummary_fallsBackToReadModelWhenSnapshotsMissing() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 3);

        ReportingReadPort.ReportingTransactionRow income = new ReportingReadPort.ReportingTransactionRow(
                null,
                "income",
                new BigDecimal("300"),
                Currency.JPY,
                LocalDate.of(2026, 3, 1));

        ReportingReadPort.ReportingTransactionRow expense = new ReportingReadPort.ReportingTransactionRow(
                null,
                "expense",
                new BigDecimal("-100"),
                Currency.JPY,
                LocalDate.of(2026, 3, 2));

        when(monthlyReportSnapshotService.currencySnapshots(userId, month)).thenReturn(List.of());
        when(reportingReadPort.findForMonth(userId, month.atDay(1), month.atEndOfMonth()))
                .thenReturn(List.of(income, expense));
        when(reportingCategoryPort.listByUser(userId)).thenReturn(List.of());

        MonthlySummaryResult response = ledgerReportingApplicationService.monthlySummary(userId, month);

        assertThat(response.summaries()).hasSize(1);
        assertThat(response.summaries().getFirst().incomeTotal()).isEqualByComparingTo("300");
        assertThat(response.summaries().getFirst().expenseTotal()).isEqualByComparingTo("100");
        assertThat(response.summaries().getFirst().balance()).isEqualByComparingTo("200");

        verify(monthlyReportSnapshotService, never()).categorySnapshots(userId, month);
    }
}
