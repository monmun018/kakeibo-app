package com.example.kakeibo.contexts.transactions.application.port;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.util.Map;
import java.util.UUID;

public interface TransactionAccountPort {

    AccountRef requireOwned(UUID userId, UUID accountId, String notFoundMessage);

    Map<UUID, String> namesByUser(UUID userId);

    record AccountRef(
            UUID id,
            UUID userId,
            Currency currency) {

        public AccountRef {
            if (id == null || userId == null || currency == null) {
                throw new IllegalArgumentException("transaction account identity and currency are required");
            }
        }

        public void assertSupports(Currency requestedCurrency) {
            if (!currency.equals(requestedCurrency)) {
                throw new IllegalArgumentException("Wallet currency must match transaction currency");
            }
        }
    }
}
