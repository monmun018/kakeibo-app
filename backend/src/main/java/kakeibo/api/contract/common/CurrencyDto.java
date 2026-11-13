package kakeibo.api.contract.common;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

/** Preserves the uppercase currency code HTTP contract at the API delivery boundary. */
public enum CurrencyDto {
    JPY,
    USD,
    VND;

    /** Parses the case-insensitive HTTP currency code. */
    @JsonCreator
    public static CurrencyDto of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("currency is required");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(c -> c.name().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("currency must be one of JPY, USD, VND"));
    }

    /** Returns the stable uppercase HTTP currency code. */
    @JsonValue
    public String code() {
        return name();
    }
}
