package com.example.kakeibo.sharedkernel.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

public enum CategoryType {
    INCOME("income"),
    EXPENSE("expense");

    private final String value;

    CategoryType(String value) {
        this.value = value;
    }

    @JsonCreator
    public static CategoryType of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("category type is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("category type must be income or expense"));
    }

    @JsonValue
    public String value() {
        return value;
    }
}
