package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository.ReadTransactionRow;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CalendarQueryServiceTest {

    @Mock private TransactionQueryRepository transactionReadPort;

    @Mock private ReportingCategoryQuery reportingCategoryQuery;

    @Mock private AccountQueryService accountQueries;

    @InjectMocks private CalendarQueryService service;

    @Test
    void countsIncomeExpenseAndTransfersIndependently() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 7);
        LocalDate date = LocalDate.of(2026, 7, 12);
        List<ReadTransactionRow> rows =
                List.of(
                        row(userId, date, "income", "1000"),
                        row(userId, date, "income", "500"),
                        row(userId, date, "expense", "-1200"),
                        row(userId, date, "expense", "-800"),
                        row(userId, date, "expense", "-300"),
                        row(userId, date, "transfer", "200"),
                        row(userId, date, "transfer", "100"));

        when(transactionReadPort.findForCalendar(
                        userId, month.atDay(1), month.atEndOfMonth(), null, null, null))
                .thenReturn(rows);
        when(reportingCategoryQuery.listByUser(userId)).thenReturn(List.of());

        CalendarDayAggregateResult day =
                service.calendarMonth(userId, month, null, null, null).days().getFirst();

        assertThat(day.incomeCount()).isEqualTo(2);
        assertThat(day.expenseCount()).isEqualTo(3);
        assertThat(day.transferCount()).isEqualTo(2);
        assertThat(day.transactionCount()).isEqualTo(7);
    }

    @Test
    void forwardsCalendarFiltersToTheReadPort() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 7);

        when(transactionReadPort.findForCalendar(
                        userId,
                        month.atDay(1),
                        month.atEndOfMonth(),
                        accountId,
                        categoryId,
                        TransactionType.EXPENSE))
                .thenReturn(List.of());
        when(reportingCategoryQuery.listByUser(userId)).thenReturn(List.of());

        service.calendarMonth(userId, month, accountId, categoryId, TransactionType.EXPENSE);

        verify(transactionReadPort)
                .findForCalendar(
                        userId,
                        month.atDay(1),
                        month.atEndOfMonth(),
                        accountId,
                        categoryId,
                        TransactionType.EXPENSE);
    }

    @Test
    void calendarDay_returnsDetailedTransactionItemsForSingleDay() {
        UUID userId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 7, 12);
        ReadTransactionRow incomeRow = row(userId, date, "income", "1500");

        when(transactionReadPort.findForCalendar(userId, date, date, null, null, null))
                .thenReturn(List.of(incomeRow));
        when(accountQueries.listByUser(any())).thenReturn(List.of());
        when(reportingCategoryQuery.listByUser(userId)).thenReturn(List.of());

        CalendarDayResult dayResult = service.calendarDay(userId, date, null, null, null);

        assertThat(dayResult.date()).isEqualTo(date);
        assertThat(dayResult.income()).isEqualByComparingTo("1500");
        assertThat(dayResult.expense()).isEqualByComparingTo("0");
        assertThat(dayResult.items()).hasSize(1);
    }

    @Test
    void calendarDay_usesProjectionViewsForAccountAndCategoryNames() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 7, 12);
        OffsetDateTime now = OffsetDateTime.parse("2026-07-12T09:00:00+09:00");

        ReadTransactionRow txRow =
                new ReadTransactionRow(
                        UUID.randomUUID(),
                        userId,
                        accountId,
                        null,
                        categoryId,
                        TransactionType.EXPENSE,
                        new BigDecimal("-500"),
                        Currency.JPY,
                        date,
                        "Lunch",
                        null,
                        "posted",
                        now,
                        now);

        AccountResult accountView =
                new AccountResult(
                        accountId,
                        userId,
                        "Wallet Cash",
                        AccountType.CASH,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.TEN,
                        null,
                        null);

        ReportingCategoryQuery.CategoryView categoryView =
                new ReportingCategoryQuery.CategoryView(categoryId, "Food", "EXPENSE", "#ff0000");

        when(transactionReadPort.findForCalendar(userId, date, date, null, null, null))
                .thenReturn(List.of(txRow));
        when(accountQueries.listByUser(any())).thenReturn(List.of(accountView));
        when(reportingCategoryQuery.listByUser(userId)).thenReturn(List.of(categoryView));

        CalendarDayResult dayResult = service.calendarDay(userId, date, null, null, null);

        assertThat(dayResult.items()).hasSize(1);
        CalendarDayTransactionResult item = dayResult.items().getFirst();
        assertThat(item.accountName()).isEqualTo("Wallet Cash");
        assertThat(item.categoryName()).isEqualTo("Food");
    }

    private static ReadTransactionRow row(UUID userId, LocalDate date, String type, String amount) {
        OffsetDateTime now = OffsetDateTime.parse("2026-07-12T09:00:00+09:00");
        return new ReadTransactionRow(
                UUID.randomUUID(),
                userId,
                UUID.randomUUID(),
                null,
                null,
                TransactionType.fromString(type),
                new BigDecimal(amount),
                Currency.JPY,
                date,
                null,
                null,
                "posted",
                now,
                now);
    }
}
