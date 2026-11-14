package kakeibo.contexts.imports.rules.domain;

import java.util.Arrays;
import java.util.Locale;

/**
 * Governs whether a rule suggestion is pre-selected automatically or offered for user selection.
 */
public enum RuleApplicationMode {
    SUGGEST((short) 1, "SUGGEST"),
    AUTO((short) 2, "AUTO");

    private final short code;
    private final String value;

    RuleApplicationMode(short code, String value) {
        this.code = code;
        this.value = value;
    }

    public short code() {
        return code;
    }

    public String value() {
        return value;
    }

    public static RuleApplicationMode fromCode(Short code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(m -> m.code == code)
                .findFirst()
                .orElseThrow(
                        () -> new IllegalArgumentException("Unknown rule application mode code: " + code));
    }

    public static RuleApplicationMode fromValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(m -> m.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown rule application mode: " + value));
    }
}
