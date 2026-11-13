package kakeibo.sharedkernel.domain;

import java.util.Locale;

/** Supported ISO-4217 currency codes for ledger accounts, budgets, and transactions. */
public enum Currency {
    JPY,
    USD,
    VND;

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

    public String code() {
        return name();
    }
}
