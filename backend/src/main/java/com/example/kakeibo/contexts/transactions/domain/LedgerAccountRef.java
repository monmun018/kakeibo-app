package com.example.kakeibo.contexts.transactions.domain;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.util.UUID;

public record LedgerAccountRef(
        UUID id,
        UUID userId,
        Currency currency) {

    public LedgerAccountRef {
        if (id == null || userId == null || currency == null) {
            throw new IllegalArgumentException("ledger account identity and currency are required");
        }
    }

    public void assertSupports(Currency requestedCurrency) {
        if (!currency.equals(requestedCurrency)) {
            throw new IllegalArgumentException("Wallet currency must match ledger transaction currency");
        }
    }
}
