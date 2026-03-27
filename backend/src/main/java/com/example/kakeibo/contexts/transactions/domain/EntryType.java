package com.example.kakeibo.contexts.transactions.domain;

import java.math.BigDecimal;

public enum EntryType {
    OPENING_BALANCE,
    INCOME,
    EXPENSE,
    TRANSFER_IN,
    TRANSFER_OUT,
    ADJUSTMENT;

    public static EntryType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return EntryType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public BigDecimal normalize(BigDecimal rawAmount) {
        if (rawAmount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        return switch (this) {
            case INCOME, TRANSFER_IN, OPENING_BALANCE -> rawAmount.abs();
            case EXPENSE, TRANSFER_OUT -> rawAmount.abs().negate();
            case ADJUSTMENT -> rawAmount;
        };
    }

    public static EntryType fromTransactionType(TransactionType transactionType) {
        if (transactionType == null) {
            throw new IllegalArgumentException("transactionType is required");
        }
        return switch (transactionType) {
            case OPENING_BALANCE -> OPENING_BALANCE;
            case INCOME -> INCOME;
            case EXPENSE -> EXPENSE;
            case ADJUSTMENT -> ADJUSTMENT;
            case TRANSFER -> throw new IllegalArgumentException("TRANSFER maps to two posting entry types");
        };
    }

    public TransactionType toTransactionType() {
        return switch (this) {
            case OPENING_BALANCE -> TransactionType.OPENING_BALANCE;
            case INCOME -> TransactionType.INCOME;
            case EXPENSE -> TransactionType.EXPENSE;
            case TRANSFER_IN, TRANSFER_OUT -> TransactionType.TRANSFER;
            case ADJUSTMENT -> TransactionType.ADJUSTMENT;
        };
    }

    public ReadTransactionType toReadType(BigDecimal amount) {
        return switch (this) {
            case TRANSFER_IN, TRANSFER_OUT -> ReadTransactionType.TRANSFER;
            case EXPENSE -> ReadTransactionType.EXPENSE;
            case INCOME, OPENING_BALANCE -> ReadTransactionType.INCOME;
            case ADJUSTMENT -> amount.signum() < 0 ? ReadTransactionType.EXPENSE : ReadTransactionType.INCOME;
        };
    }
}
