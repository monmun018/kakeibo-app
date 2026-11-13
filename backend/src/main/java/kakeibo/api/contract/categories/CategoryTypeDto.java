package kakeibo.api.contract.categories;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

/** Preserves the lowercase category-type HTTP contract at the API delivery boundary. */
public enum CategoryTypeDto {
    INCOME("income"),
    EXPENSE("expense");

    private final String value;

    CategoryTypeDto(String value) {
        this.value = value;
    }

    /** Parses the case-insensitive HTTP category type value. */
    @JsonCreator
    public static CategoryTypeDto of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("category type is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("category type must be income or expense"));
    }

    /** Returns the stable lowercase HTTP category type value. */
    @JsonValue
    public String value() {
        return value;
    }
}
