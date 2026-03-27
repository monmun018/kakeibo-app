package com.example.kakeibo.contexts.imports;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ParsedTransaction(
        LocalDate txnDate,
        String description,
        BigDecimal amountSigned,
        String currency,
        Type type,
        BigDecimal runningBalance,
        String rawLine) {

    public enum Type {
        INCOME,
        EXPENSE
    }
}
