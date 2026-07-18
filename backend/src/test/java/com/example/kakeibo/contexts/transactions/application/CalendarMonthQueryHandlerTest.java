package com.example.kakeibo.contexts.transactions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.reporting.application.port.ReportingCategoryPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort.ReadTransactionRow;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CalendarMonthQueryHandlerTest {

    @Mock
    private TransactionReadPort transactionReadPort;

    @Mock
    private ReportingCategoryPort reportingCategoryPort;

    @InjectMocks
    private CalendarMonthQueryHandler handler;

    @Test
    void countsIncomeExpenseAndTransfersIndependently() {
        UUID userId = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 7);
        LocalDate date = LocalDate.of(2026, 7, 12);
        List<ReadTransactionRow> rows = List.of(
                row(userId, date, "income", "1000"),
                row(userId, date, "income", "500"),
                row(userId, date, "expense", "-1200"),
                row(userId, date, "expense", "-800"),
                row(userId, date, "expense", "-300"),
                row(userId, date, "transfer", "200"),
                row(userId, date, "transfer", "100"));

        when(transactionReadPort.findForCalendar(
                userId, month.atDay(1), month.atEndOfMonth(), null, null, null)).thenReturn(rows);
        when(reportingCategoryPort.listByUser(userId)).thenReturn(List.of());

        CalendarDayAggregateResult day = handler.handle(userId, month, null, null, null).days().getFirst();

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
                userId, month.atDay(1), month.atEndOfMonth(), accountId, categoryId, "expense"))
                .thenReturn(List.of());
        when(reportingCategoryPort.listByUser(userId)).thenReturn(List.of());

        handler.handle(userId, month, accountId, categoryId, ReadTransactionType.EXPENSE);

        verify(transactionReadPort).findForCalendar(
                userId, month.atDay(1), month.atEndOfMonth(), accountId, categoryId, "expense");
    }

    private static ReadTransactionRow row(UUID userId, LocalDate date, String type, String amount) {
        OffsetDateTime now = OffsetDateTime.parse("2026-07-12T09:00:00+09:00");
        return new ReadTransactionRow(
                UUID.randomUUID(),
                userId,
                UUID.randomUUID(),
                null,
                null,
                type,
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
