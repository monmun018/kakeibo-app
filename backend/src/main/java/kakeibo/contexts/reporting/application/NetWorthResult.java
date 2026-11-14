package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Net-worth projection converted into {@code baseCurrency}, including per-account balances. */
public record NetWorthResult(String baseCurrency, BigDecimal total, List<AccountBalance> accounts) {

    /** Account balance entry carrying both native-currency balance and {@code balanceInBase}. */
    public record AccountBalance(
            UUID accountId,
            String name,
            String type,
            String currency,
            String icon,
            String color,
            BigDecimal balance,
            BigDecimal balanceInBase) {}
}
