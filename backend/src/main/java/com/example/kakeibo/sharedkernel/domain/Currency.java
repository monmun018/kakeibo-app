package com.example.kakeibo.sharedkernel.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum Currency {
    JPY,
    USD,
    VND;

    @JsonCreator
    public static Currency of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("currency is required");
        }
        try {
            return Currency.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("currency must be one of JPY, USD, VND", ex);
        }
    }

    @JsonValue
    public String code() {
        return name();
    }
}
