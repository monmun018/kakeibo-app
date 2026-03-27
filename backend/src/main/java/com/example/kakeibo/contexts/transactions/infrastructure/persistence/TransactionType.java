package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.math.BigDecimal;

public enum TransactionType {
    OPENING_BALANCE,
    INCOME,
    EXPENSE,
    TRANSFER_IN,
    TRANSFER_OUT,
    ADJUSTMENT;

    public static TransactionType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return TransactionType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public BigDecimal normalizeAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            return null;
        }
        return switch (this) {
            case INCOME, TRANSFER_IN, OPENING_BALANCE -> rawAmount.abs();
            case EXPENSE, TRANSFER_OUT -> rawAmount.abs().negate();
            case ADJUSTMENT -> rawAmount;
        };
    }
}
