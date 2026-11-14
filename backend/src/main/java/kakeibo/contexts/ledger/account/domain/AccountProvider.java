package kakeibo.contexts.ledger.account.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import kakeibo.sharedkernel.domain.Currency;

/**
 * Enumerates supported third-party account providers with their persistent numeric codes and
 * allowed constraints.
 */
public enum AccountProvider {
    MUFG((short) 101, "mufg", "MUFG", Set.of(AccountType.BANK), Set.of(Currency.JPY)),
    SMBC((short) 102, "smbc", "SMBC", Set.of(AccountType.BANK), Set.of(Currency.JPY)),
    MIZUHO((short) 103, "mizuho", "Mizuho", Set.of(AccountType.BANK), Set.of(Currency.JPY)),
    SUICA((short) 201, "suica", "Suica", Set.of(AccountType.EWALLET), Set.of(Currency.JPY)),
    PAYPAY((short) 202, "paypay", "PayPay", Set.of(AccountType.EWALLET), Set.of(Currency.JPY)),
    PAIDY(
            (short) 301,
            "paidy",
            "Paidy",
            Set.of(AccountType.CARD, AccountType.EWALLET),
            Set.of(Currency.JPY));

    private final short code;
    private final String key;
    private final String label;
    private final Set<AccountType> allowedTypes;
    private final Set<Currency> allowedCurrencies;

    AccountProvider(
            short code,
            String key,
            String label,
            Set<AccountType> allowedTypes,
            Set<Currency> allowedCurrencies) {
        this.code = code;
        this.key = key;
        this.label = label;
        this.allowedTypes = allowedTypes;
        this.allowedCurrencies = allowedCurrencies;
    }

    public short code() {
        return code;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    public Set<AccountType> allowedTypes() {
        return allowedTypes;
    }

    public Set<Currency> allowedCurrencies() {
        return allowedCurrencies;
    }

    /** Checks whether this provider supports the given account type and currency. */
    public boolean supports(AccountType type, Currency currency) {
        return allowedTypes.contains(type) && allowedCurrencies.contains(currency);
    }

    /** Resolves an account provider from its persistent numeric code. */
    public static AccountProvider fromCode(Short code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(p -> p.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown account provider code: " + code));
    }

    /** Resolves an account provider from its string key (case-insensitive). */
    public static AccountProvider fromKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String normalized = key.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(p -> p.key.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown account provider key: " + key));
    }
}
