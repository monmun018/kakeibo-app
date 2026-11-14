package kakeibo.contexts.ledger.account.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;

/** Domain aggregate representing a user's wallet or account in the ledger. */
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
        OffsetDateTime updatedAt,
        AccountProvider provider,
        OffsetDateTime archivedAt) {

    /** Creates an unarchived wallet account with the given optional provider. */
    public WalletAccount(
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
            OffsetDateTime updatedAt,
            AccountProvider provider) {
        this(
                id,
                userId,
                name,
                type,
                currency,
                icon,
                color,
                startingBalance,
                startingBalanceAt,
                currentBalance,
                createdAt,
                updatedAt,
                provider,
                null);
    }

    /** Creates an unarchived wallet account with no linked provider. */
    public WalletAccount(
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
        this(
                id,
                userId,
                name,
                type,
                currency,
                icon,
                color,
                startingBalance,
                startingBalanceAt,
                currentBalance,
                createdAt,
                updatedAt,
                null,
                null);
    }

    /**
     * Validates required wallet identity, metadata, and provider/currency compatibility.
     *
     * @throws IllegalArgumentException if {@code userId}, {@code name}, {@code type}, or
     *     {@code currency} is missing/blank, or if {@code provider} does not support the type and
     *     currency
     */
    public WalletAccount {
        if (userId == null) {
            throw new IllegalArgumentException("wallet user id is required");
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
        if (provider != null && !provider.supports(type, currency)) {
            throw new IllegalArgumentException(
                    "Provider "
                            + provider.name()
                            + " does not support account type "
                            + type.value()
                            + " and currency "
                            + currency.code());
        }
    }

    /** Throws {@link IllegalArgumentException} if this account is not owned by {@code expectedUserId}. */
    public void assertOwnedBy(UUID expectedUserId) {
        if (!userId.equals(expectedUserId)) {
            throw new IllegalArgumentException("Wallet does not belong to user");
        }
    }

    /** Throws {@link IllegalArgumentException} if this account's currency differs from {@code requestedCurrency}. */
    public void assertSupports(Currency requestedCurrency) {
        if (!currency.equals(requestedCurrency)) {
            throw new IllegalArgumentException("Wallet currency must match transaction currency");
        }
    }

    /** Asserts whether this account's currency can change to the requested currency. */
    public void assertCurrencyCanChangeTo(Currency requestedCurrency, boolean hasTransactions) {
        if (requestedCurrency == null || requestedCurrency.equals(currency)) {
            return;
        }
        if (hasTransactions) {
            throw new AccountCurrencyCannotChangeException();
        }
    }

    /** Returns whether this account has been archived. */
    public boolean isArchived() {
        return archivedAt != null;
    }

    /** Returns a copy of this account with archivedAt set to the given timestamp. */
    public WalletAccount archive(OffsetDateTime when) {
        OffsetDateTime timestamp = when != null ? when : OffsetDateTime.now();
        return new WalletAccount(
                id,
                userId,
                name,
                type,
                currency,
                icon,
                color,
                startingBalance,
                startingBalanceAt,
                currentBalance,
                createdAt,
                timestamp,
                provider,
                timestamp);
    }

    /** Returns a copy of this account restored from archive with archivedAt cleared. */
    public WalletAccount unarchive(OffsetDateTime when) {
        OffsetDateTime timestamp = when != null ? when : OffsetDateTime.now();
        return new WalletAccount(
                id,
                userId,
                name,
                type,
                currency,
                icon,
                color,
                startingBalance,
                startingBalanceAt,
                currentBalance,
                createdAt,
                timestamp,
                provider,
                null);
    }

    /**
     * Returns an updated copy preserving existing fields (including {@code provider}) whenever the
     * corresponding argument is {@code null}.
     */
    public WalletAccount withMetadata(
            String nextName,
            AccountType nextType,
            Currency nextCurrency,
            String nextIcon,
            String nextColor,
            OffsetDateTime nextUpdatedAt) {
        return withMetadata(
                nextName, nextType, nextCurrency, nextIcon, nextColor, nextUpdatedAt, this.provider);
    }

    /**
     * Returns an updated copy preserving existing fields when arguments are {@code null}, while
     * explicitly replacing {@code provider} and re-validating provider compatibility.
     */
    public WalletAccount withMetadata(
            String nextName,
            AccountType nextType,
            Currency nextCurrency,
            String nextIcon,
            String nextColor,
            OffsetDateTime nextUpdatedAt,
            AccountProvider nextProvider) {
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
                nextUpdatedAt != null ? nextUpdatedAt : updatedAt,
                nextProvider,
                archivedAt);
    }
}
