package kakeibo.contexts.ledger.transaction.domain;

import java.math.BigDecimal;
import kakeibo.sharedkernel.domain.Currency;

/** Couples a decimal amount with its Ledger currency. */
public record Money(BigDecimal amount, Currency currency) {

    /** Ensures every monetary value has both an amount and currency. */
    public Money {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        if (currency == null) {
            throw new IllegalArgumentException("currency is required");
        }
    }

    /** Converts a stable currency code while preserving the supplied decimal amount. */
    public Money(BigDecimal amount, String currency) {
        this(amount, Currency.of(currency));
    }

    /** Returns the same currency with the opposite signed amount. */
    public Money negate() {
        return new Money(amount.negate(), currency);
    }

    /**
     * Enforces the strictly positive amount required by transaction recording and update commands.
     */
    public Money requirePositive() {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        return this;
    }

    /** Returns the stable ISO-style currency code used by external and persistence contracts. */
    public String currencyCode() {
        return currency.code();
    }
}
