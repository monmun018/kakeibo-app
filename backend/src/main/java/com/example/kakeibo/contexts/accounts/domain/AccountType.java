package com.example.kakeibo.contexts.accounts.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

public enum AccountType {
    CASH("cash"),
    BANK("bank"),
    CARD("card"),
    EWALLET("ewallet");

    private final String value;

    AccountType(String value) {
        this.value = value;
    }

    @JsonCreator
    public static AccountType of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("account type is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("account type must be one of cash, bank, card, ewallet"));
    }

    @JsonValue
    public String value() {
        return value;
    }
}
