package com.example.kakeibo.contexts.transactions.domain;

public enum TransactionType {
    OPENING_BALANCE,
    INCOME,
    EXPENSE,
    TRANSFER,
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

    public boolean isSingleWallet() {
        return this != TRANSFER;
    }
}
