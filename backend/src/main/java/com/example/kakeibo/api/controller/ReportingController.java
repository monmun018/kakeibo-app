package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.reporting.ReportingDtos.CalendarDayResponse;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.CalendarDayTransaction;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.CalendarMonthResponse;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.CashflowDay;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.CashflowRangeResponse;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.CategorySummary;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.CurrencySummary;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.MonthlySummaryResponse;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.NetWorthAccount;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.NetWorthResponse;
import com.example.kakeibo.api.contract.reporting.ReportingDtos.TopCategory;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.contexts.reporting.application.MonthlySummaryResult;
import com.example.kakeibo.contexts.reporting.application.NetWorthResult;
import com.example.kakeibo.contexts.reporting.application.ReportingApplicationService;
import com.example.kakeibo.contexts.reporting.application.CategorySummaryResult;
import com.example.kakeibo.contexts.reporting.application.CurrencySummaryResult;
import com.example.kakeibo.contexts.transactions.application.CalendarDayAggregateResult;
import com.example.kakeibo.contexts.transactions.application.CalendarDayResult;
import com.example.kakeibo.contexts.transactions.application.CalendarDayTransactionResult;
import com.example.kakeibo.contexts.transactions.application.CalendarMonthResult;
import com.example.kakeibo.contexts.transactions.application.CashflowRangeResult;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
public class ReportingController {

    private final ReportingApplicationService reportingApplicationService;

    public ReportingController(ReportingApplicationService reportingApplicationService) {
        this.reportingApplicationService = reportingApplicationService;
    }

    @GetMapping("/monthly-summary")
    public ResponseEntity<MonthlySummaryResponse> monthlySummary(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("month") @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ResponseEntity.ok(toResponse(reportingApplicationService.monthlySummary(principal.id(), month)));
    }

    @GetMapping("/calendar-month")
    public ResponseEntity<CalendarMonthResponse> calendarMonth(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("month") @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(name = "accountId", required = false) UUID accountId,
            @RequestParam(name = "categoryId", required = false) UUID categoryId,
            @RequestParam(name = "type", required = false) String type) {
        return ResponseEntity.ok(toResponse(reportingApplicationService.calendarMonth(
                principal.id(),
                month,
                accountId,
                categoryId,
                normalizeType(type))));
    }

    @GetMapping("/calendar-day")
    public ResponseEntity<CalendarDayResponse> calendarDay(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "accountId", required = false) UUID accountId,
            @RequestParam(name = "categoryId", required = false) UUID categoryId,
            @RequestParam(name = "type", required = false) String type) {
        return ResponseEntity.ok(toResponse(reportingApplicationService.calendarDay(
                principal.id(),
                date,
                accountId,
                categoryId,
                normalizeType(type))));
    }

    @GetMapping("/net-worth")
    public ResponseEntity<NetWorthResponse> netWorth(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(toResponse(reportingApplicationService.netWorth(principal.id())));
    }

    @GetMapping("/cashflow-range")
    public ResponseEntity<CashflowRangeResponse> cashflowRange(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(toResponse(reportingApplicationService.cashflowRange(principal.id(), from, to)));
    }

    private ReadTransactionType normalizeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return ReadTransactionType.of(raw);
    }

    private MonthlySummaryResponse toResponse(MonthlySummaryResult result) {
        return new MonthlySummaryResponse(
                result.summaries().stream().map(this::toResponse).toList(),
                result.baseCurrency(),
                result.totalIncomeInBase(),
                result.totalExpenseInBase());
    }

    private CurrencySummary toResponse(CurrencySummaryResult result) {
        return new CurrencySummary(
                result.currency(),
                result.incomeTotal(),
                result.expenseTotal(),
                result.balance(),
                result.byCategory().stream().map(this::toResponse).toList());
    }

    private CategorySummary toResponse(CategorySummaryResult result) {
        return new CategorySummary(result.categoryId(), result.name(), result.type(), result.total());
    }

    private CalendarMonthResponse toResponse(CalendarMonthResult result) {
        return new CalendarMonthResponse(
                result.month(),
                result.days().stream()
                        .map(day -> new com.example.kakeibo.api.contract.reporting.ReportingDtos.CalendarDayAggregate(
                                day.date(),
                                day.income(),
                                day.expense(),
                                day.net(),
                                day.transferCount(),
                                day.incomeCount(),
                                day.expenseCount(),
                                day.transactionCount(),
                                day.topCategories().stream()
                                        .map(top -> new TopCategory(
                                                top.categoryId(),
                                                top.categoryName(),
                                                top.color(),
                                                top.transactionCount(),
                                                top.amount()))
                                        .toList()))
                        .toList());
    }

    private CalendarDayResponse toResponse(CalendarDayResult result) {
        return new CalendarDayResponse(
                result.date(),
                result.income(),
                result.expense(),
                result.net(),
                result.transferCount(),
                result.items().stream().map(this::toResponse).toList());
    }

    private CalendarDayTransaction toResponse(CalendarDayTransactionResult result) {
        return new CalendarDayTransaction(
                result.transactionId(),
                result.type(),
                result.accountId(),
                result.accountName(),
                result.toAccountId(),
                result.toAccountName(),
                result.categoryId(),
                result.categoryName(),
                result.amount(),
                result.currency(),
                result.txnDate(),
                result.note(),
                result.postingStatus());
    }

    private NetWorthResponse toResponse(NetWorthResult result) {
        return new NetWorthResponse(
                result.baseCurrency(),
                result.total(),
                result.accounts().stream()
                        .map(account -> new NetWorthAccount(
                                account.accountId(),
                                account.name(),
                                account.type(),
                                account.currency(),
                                account.icon(),
                                account.color(),
                                account.balance(),
                                account.balanceInBase()))
                        .toList());
    }

    private CashflowRangeResponse toResponse(CashflowRangeResult result) {
        return new CashflowRangeResponse(
                result.baseCurrency(),
                result.days().stream()
                        .map(day -> new CashflowDay(day.date(), day.income(), day.expense(), day.net()))
                        .toList());
    }
}
