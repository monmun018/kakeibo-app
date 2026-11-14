package kakeibo.contexts.ledger.account.domain;

import java.util.Arrays;
import java.util.Locale;

/** Supported wallet account types and their persisted lowercase string values. */
public enum AccountType {
    CASH("cash"),
    BANK("bank"),
    CARD("card"),
    EWALLET("ewallet");

    private final String value;

    AccountType(String value) {
        this.value = value;
    }

    /**
     * Parses a raw account type string after trimming and lowercasing.
     *
     * @throws IllegalArgumentException if {@code raw} is null, blank, or not one of {@code cash},
     *     {@code bank}, {@code card}, or {@code ewallet}
     */
    public static AccountType of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("account type is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.value.equals(normalized))
                .findFirst()
                .orElseThrow(
                        () ->
                                new IllegalArgumentException(
                                        "account type must be one of cash, bank, card, ewallet"));
    }

    public String value() {
        return value;
    }
}
