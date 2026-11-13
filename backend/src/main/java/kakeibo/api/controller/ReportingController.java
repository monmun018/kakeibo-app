package kakeibo.api.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import kakeibo.api.contract.reporting.ReportingDtos.BaseCategorySummary;
import kakeibo.api.contract.reporting.ReportingDtos.CalendarDayResponse;
import kakeibo.api.contract.reporting.ReportingDtos.CalendarDayTransaction;
import kakeibo.api.contract.reporting.ReportingDtos.CalendarMonthResponse;
import kakeibo.api.contract.reporting.ReportingDtos.CashflowDay;
import kakeibo.api.contract.reporting.ReportingDtos.CashflowRangeResponse;
import kakeibo.api.contract.reporting.ReportingDtos.CategorySummary;
import kakeibo.api.contract.reporting.ReportingDtos.CurrencySummary;
import kakeibo.api.contract.reporting.ReportingDtos.MonthlySummaryResponse;
import kakeibo.api.contract.reporting.ReportingDtos.NetWorthAccount;
import kakeibo.api.contract.reporting.ReportingDtos.NetWorthResponse;
import kakeibo.api.contract.reporting.ReportingDtos.TopCategory;
import kakeibo.api.contract.transactions.TransactionTypeDto;
import kakeibo.api.mapper.CategoryTypeMapper;
import kakeibo.api.mapper.CurrencyMapper;
import kakeibo.api.mapper.TransactionTypeMapper;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.reporting.application.BaseCategorySummaryResult;
import kakeibo.contexts.reporting.application.CalendarDayResult;
import kakeibo.contexts.reporting.application.CalendarDayTransactionResult;
import kakeibo.contexts.reporting.application.CalendarMonthResult;
import kakeibo.contexts.reporting.application.CalendarQueryService;
import kakeibo.contexts.reporting.application.CashflowQueryService;
import kakeibo.contexts.reporting.application.CashflowRangeResult;
import kakeibo.contexts.reporting.application.CategorySummaryResult;
import kakeibo.contexts.reporting.application.CurrencySummaryResult;
import kakeibo.contexts.reporting.application.MonthlySummaryQueryService;
import kakeibo.contexts.reporting.application.MonthlySummaryResult;
import kakeibo.contexts.reporting.application.NetWorthQueryService;
import kakeibo.contexts.reporting.application.NetWorthResult;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST boundary exposing authenticated user financial reporting projections. */
@RestController
@RequestMapping("/reports")
public class ReportingController {

    private final MonthlySummaryQueryService monthlySummaryQueryService;
    private final CalendarQueryService calendarQueryService;
    private final NetWorthQueryService netWorthQueryService;
    private final CashflowQueryService cashflowQueryService;

    /** Creates the reporting controller backed by monthly, calendar, net-worth, and cashflow query services. */
    public ReportingController(
            MonthlySummaryQueryService monthlySummaryQueryService,
            CalendarQueryService calendarQueryService,
            NetWorthQueryService netWorthQueryService,
            CashflowQueryService cashflowQueryService) {
        this.monthlySummaryQueryService = monthlySummaryQueryService;
        this.calendarQueryService = calendarQueryService;
        this.netWorthQueryService = netWorthQueryService;
        this.cashflowQueryService = cashflowQueryService;
    }

    /** Returns the authenticated user's monthly income/expense/budget summary for {@code month} ({@code yyyy-MM}). */
    @GetMapping("/monthly-summary")
    public ResponseEntity<MonthlySummaryResponse> monthlySummary(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("month") @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ResponseEntity.ok(
                toResponse(monthlySummaryQueryService.monthlySummary(principal.id(), month)));
    }

    /** Returns the calendar-month transaction projection for {@code month} with optional account, category, and type filters. */
    @GetMapping("/calendar-month")
    public ResponseEntity<CalendarMonthResponse> calendarMonth(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("month") @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(name = "accountId", required = false) UUID accountId,
            @RequestParam(name = "categoryId", required = false) UUID categoryId,
            @RequestParam(name = "type", required = false) String type) {
        return ResponseEntity.ok(
                toResponse(
                        calendarQueryService.calendarMonth(
                                principal.id(), month, accountId, categoryId, normalizeType(type))));
    }

    /** Returns the single-day transaction projection for {@code date} with optional account, category, and type filters. */
    @GetMapping("/calendar-day")
    public ResponseEntity<CalendarDayResponse> calendarDay(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "accountId", required = false) UUID accountId,
            @RequestParam(name = "categoryId", required = false) UUID categoryId,
            @RequestParam(name = "type", required = false) String type) {
        return ResponseEntity.ok(
                toResponse(
                        calendarQueryService.calendarDay(
                                principal.id(), date, accountId, categoryId, normalizeType(type))));
    }

    /** Returns the authenticated user's current net-worth projection across accounts. */
    @GetMapping("/net-worth")
    public ResponseEntity<NetWorthResponse> netWorth(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(toResponse(netWorthQueryService.netWorth(principal.id())));
    }

    /** Returns the authenticated user's cashflow projection over the inclusive {@code [from, to]} date range. */
    @GetMapping("/cashflow-range")
    public ResponseEntity<CashflowRangeResponse> cashflowRange(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(
                toResponse(cashflowQueryService.cashflowRange(principal.id(), from, to)));
    }

    private TransactionType normalizeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return TransactionTypeMapper.toDomain(TransactionTypeDto.of(raw));
    }

    private MonthlySummaryResponse toResponse(MonthlySummaryResult result) {
        return new MonthlySummaryResponse(
                result.summaries().stream().map(this::toResponse).toList(),
                result.baseCurrency(),
                result.totalIncomeInBase(),
                result.totalExpenseInBase(),
                result.categoryRankingInBase().stream().map(this::toResponse).toList());
    }

    private BaseCategorySummary toResponse(BaseCategorySummaryResult result) {
        return new BaseCategorySummary(
                result.categoryId(),
                result.categoryName(),
                result.color(),
                result.totalInBase(),
                result.share());
    }

    private CurrencySummary toResponse(CurrencySummaryResult result) {
        return new CurrencySummary(
                CurrencyMapper.toDto(result.currency()),
                result.incomeTotal(),
                result.expenseTotal(),
                result.balance(),
                result.byCategory().stream().map(this::toResponse).toList());
    }

    private CategorySummary toResponse(CategorySummaryResult result) {
        return new CategorySummary(
                result.categoryId(),
                result.name(),
                CategoryTypeMapper.toDto(result.type()),
                result.total());
    }

    private CalendarMonthResponse toResponse(CalendarMonthResult result) {
        return new CalendarMonthResponse(
                result.month(),
                result.days().stream()
                        .map(
                                day ->
                                        new kakeibo.api.contract.reporting.ReportingDtos.CalendarDayAggregate(
                                                day.date(),
                                                day.income(),
                                                day.expense(),
                                                day.net(),
                                                day.transferCount(),
                                                day.incomeCount(),
                                                day.expenseCount(),
                                                day.transactionCount(),
                                                day.topCategories().stream()
                                                        .map(
                                                                top ->
                                                                        new TopCategory(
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
                TransactionTypeMapper.toRead(result.type()),
                result.accountId(),
                result.accountName(),
                result.toAccountId(),
                result.toAccountName(),
                result.categoryId(),
                result.categoryName(),
                result.amount(),
                CurrencyMapper.toDto(result.currency()),
                result.txnDate(),
                result.note(),
                result.postingStatus(),
                result.originKind(),
                result.originAccountName(),
                result.originTransferDirection());
    }

    private NetWorthResponse toResponse(NetWorthResult result) {
        return new NetWorthResponse(
                result.baseCurrency(),
                result.total(),
                result.accounts().stream()
                        .map(
                                account ->
                                        new NetWorthAccount(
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
