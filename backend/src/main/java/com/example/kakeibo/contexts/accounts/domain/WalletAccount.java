package com.example.kakeibo.contexts.accounts.domain;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record WalletAccount(
        UUID id,
        UUID userId,
        String name,
        AccountType type,
        Currency currency,
        String icon,
        String color,
        BigDecimal startingBalance,
        LocalDate startingBalanceAt,
        BigDecimal currentBalance,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public WalletAccount {
        if (id == null || userId == null) {
            throw new IllegalArgumentException("wallet identity is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("wallet name is required");
        }
        if (type == null) {
            throw new IllegalArgumentException("wallet type is required");
        }
        if (currency == null) {
            throw new IllegalArgumentException("wallet currency is required");
        }
    }

    public void assertOwnedBy(UUID expectedUserId) {
        if (!userId.equals(expectedUserId)) {
            throw new IllegalArgumentException("Wallet does not belong to user");
        }
    }

    public void assertSupports(Currency requestedCurrency) {
        if (!currency.equals(requestedCurrency)) {
            throw new IllegalArgumentException("Wallet currency must match transaction currency");
        }
    }

    public void assertCurrencyCanChangeTo(Currency requestedCurrency, boolean hasTransactions) {
        if (requestedCurrency == null || requestedCurrency.equals(currency)) {
            return;
        }
        if (hasTransactions) {
            throw new IllegalArgumentException("Wallet currency cannot change after transactions exist");
        }
    }

    public WalletAccount withMetadata(
            String nextName,
            AccountType nextType,
            Currency nextCurrency,
            String nextIcon,
            String nextColor,
            OffsetDateTime nextUpdatedAt) {
        return new WalletAccount(
                id,
                userId,
                nextName != null ? nextName : name,
                nextType != null ? nextType : type,
                nextCurrency != null ? nextCurrency : currency,
                nextIcon != null ? nextIcon : icon,
                nextColor != null ? nextColor : color,
                startingBalance,
                startingBalanceAt,
                currentBalance,
                createdAt,
                nextUpdatedAt != null ? nextUpdatedAt : updatedAt);
    }
}
