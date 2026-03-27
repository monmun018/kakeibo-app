package com.example.kakeibo.contexts.transactions.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

public enum ReadTransactionType {
    INCOME("income"),
    EXPENSE("expense"),
    TRANSFER("transfer");

    private final String value;

    ReadTransactionType(String value) {
        this.value = value;
    }

    @JsonCreator
    public static ReadTransactionType of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("read transaction type is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("type must be one of income, expense, transfer"));
    }

    @JsonValue
    public String value() {
        return value;
    }
}
