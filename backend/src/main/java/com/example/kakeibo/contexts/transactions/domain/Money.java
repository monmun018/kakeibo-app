package com.example.kakeibo.contexts.transactions.domain;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;

public record Money(BigDecimal amount, Currency currency) {

    public Money {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        if (currency == null) {
            throw new IllegalArgumentException("currency is required");
        }
    }

    public Money(BigDecimal amount, String currency) {
        this(amount, Currency.of(currency));
    }

    public Money negate() {
        return new Money(amount.negate(), currency);
    }

    public String currencyCode() {
        return currency.code();
    }
}
