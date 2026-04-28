package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import com.example.kakeibo.contexts.reporting.application.FxConversionService;
import com.example.kakeibo.contexts.transactions.application.port.TransactionReadPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Returns a dense (gap-filled) per-day cashflow aggregate for a given date range.
 *
 * <p>All transactions are converted to the requesting user's base currency before aggregation so
 * that dashboards can display a single comparable trend regardless of multi-currency data.
 */
@Service
public class CashflowRangeQueryHandler {

    private final TransactionReadPort transactionReadPort;
    private final IdentityUserAccessPort identityUserAccessPort;
    private final FxConversionService fxConversionService;

    public CashflowRangeQueryHandler(
            TransactionReadPort transactionReadPort,
            IdentityUserAccessPort identityUserAccessPort,
            FxConversionService fxConversionService) {
        this.transactionReadPort = transactionReadPort;
        this.identityUserAccessPort = identityUserAccessPort;
        this.fxConversionService = fxConversionService;
    }

    @Transactional(readOnly = true)
    public CashflowRangeResult handle(UUID userId, LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("from and to are required");
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("to must not be before from");
        }
        IdentityUser user = identityUserAccessPort.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
        String baseCurrency = user.baseCurrency() != null && !user.baseCurrency().isBlank()
                ? user.baseCurrency().trim().toUpperCase()
                : fxConversionService.baseCurrency();

        List<TransactionReadPort.ReadTransactionRow> rows =
                transactionReadPort.findForCalendar(userId, from, to, null, null, null);

        Map<LocalDate, BigDecimal[]> perDay = new HashMap<>();
        for (TransactionReadPort.ReadTransactionRow row : rows) {
            LocalDate date = row.txnDate();
            BigDecimal[] slot = perDay.computeIfAbsent(date, k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal amountInBase = fxConversionService.convert(
                    row.amount() != null ? row.amount().abs() : BigDecimal.ZERO,
                    row.currency() != null ? row.currency().code() : baseCurrency,
                    baseCurrency);
            switch (ReadTransactionType.of(row.type())) {
                case INCOME -> slot[0] = slot[0].add(amountInBase);
                case EXPENSE -> slot[1] = slot[1].add(amountInBase);
                default -> {
                    // transfers are not money leaving/entering the ledger across both sides
                }
            }
        }

        List<CashflowRangeResult.CashflowDayResult> days = new ArrayList<>();
        LocalDate cursor = from;
        while (!cursor.isAfter(to)) {
            BigDecimal[] slot = perDay.getOrDefault(cursor, new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal income = slot[0];
            BigDecimal expense = slot[1];
            days.add(new CashflowRangeResult.CashflowDayResult(cursor, income, expense, income.subtract(expense)));
            cursor = cursor.plusDays(1);
        }
        return new CashflowRangeResult(baseCurrency, days);
    }
}
