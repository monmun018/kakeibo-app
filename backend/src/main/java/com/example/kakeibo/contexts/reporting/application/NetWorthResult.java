package com.example.kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record NetWorthResult(
        String baseCurrency,
        BigDecimal total,
        List<AccountBalance> accounts) {

    public record AccountBalance(
            UUID accountId,
            String name,
            String type,
            String currency,
            String icon,
            String color,
            BigDecimal balance,
            BigDecimal balanceInBase) {
    }
}
