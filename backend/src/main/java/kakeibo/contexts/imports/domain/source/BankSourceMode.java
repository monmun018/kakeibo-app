package kakeibo.contexts.imports.domain.source;

import java.util.Arrays;
import java.util.Locale;

/** Describes the fidelity mode of an imported bank transaction. */
public enum BankSourceMode {
    STRICT((short) 1, "STRICT"),
    FLEXIBLE((short) 2, "FLEXIBLE");

    private final short code;
    private final String value;

    BankSourceMode(short code, String value) {
        this.code = code;
        this.value = value;
    }

    public short code() {
        return code;
    }

    public String value() {
        return value;
    }

    /** Resolves a bank source mode from its persistent numeric code. */
    public static BankSourceMode fromCode(Short code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(m -> m.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown bank source mode code: " + code));
    }

    /** Resolves a bank source mode from its string representation (case-insensitive). */
    public static BankSourceMode fromValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(m -> m.value.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown bank source mode: " + value));
    }

    public static BankSourceMode fromName(String name) {
        return fromValue(name);
    }
}
