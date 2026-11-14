package kakeibo.contexts.imports.rules.domain;

import java.util.Arrays;

/** Categorizes the type of recommendation produced by a bank import rule. */
public enum RuleActionKind {
    CATEGORY((short) 1, "category"),
    TRANSFER_TARGET((short) 2, "transfer_target");

    private final short code;
    private final String value;

    RuleActionKind(short code, String value) {
        this.code = code;
        this.value = value;
    }

    public short code() {
        return code;
    }

    public String value() {
        return value;
    }

    public static RuleActionKind fromCode(Short code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(k -> k.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown rule action kind code: " + code));
    }

    public static RuleActionKind fromValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toLowerCase();
        return Arrays.stream(values())
                .filter(k -> k.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown rule action kind: " + value));
    }
}
