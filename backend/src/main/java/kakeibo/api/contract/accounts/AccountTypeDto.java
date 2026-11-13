package kakeibo.api.contract.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

/** Preserves the lowercase account-type HTTP contract at the API delivery boundary. */
public enum AccountTypeDto {
    CASH("cash"),
    BANK("bank"),
    CARD("card"),
    EWALLET("ewallet");

    private final String value;

    AccountTypeDto(String value) {
        this.value = value;
    }

    /** Parses the case-insensitive HTTP account type value. */
    @JsonCreator
    public static AccountTypeDto of(String raw) {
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

    /** Returns the stable lowercase HTTP account type value. */
    @JsonValue
    public String value() {
        return value;
    }
}
