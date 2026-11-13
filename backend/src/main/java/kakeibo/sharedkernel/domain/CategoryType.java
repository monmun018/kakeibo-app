package kakeibo.sharedkernel.domain;

import java.util.Arrays;
import java.util.Locale;

/** Canonical direction of a ledger category ({@code INCOME} or {@code EXPENSE}). */
public enum CategoryType {
    INCOME("income"),
    EXPENSE("expense");

    private final String value;

    CategoryType(String value) {
        this.value = value;
    }

    /**
     * Parses a case-insensitive category type ({@code income} or {@code expense}), rejecting null,
     * blank, or unsupported values with {@link IllegalArgumentException}.
     */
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

    public String value() {
        return value;
    }
}
