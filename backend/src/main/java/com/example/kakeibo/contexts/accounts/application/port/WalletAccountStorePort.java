package com.example.kakeibo.contexts.accounts.application.port;

import com.example.kakeibo.contexts.accounts.domain.AccountType;
import com.example.kakeibo.contexts.accounts.domain.WalletAccount;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface WalletAccountStorePort {

    WalletAccount create(
            UUID userId,
            String name,
            AccountType type,
            Currency currency,
            String icon,
            String color,
            OffsetDateTime now);

    WalletAccount requireOwned(UUID userId, UUID accountId);

    WalletAccount requireById(UUID accountId);

    List<WalletAccount> listByUser(UUID userId);

    WalletAccount save(WalletAccount walletAccount);

    boolean hasLedgerEntries(UUID userId, UUID accountId);

    long purgeSoftDeletedLedgerEntries(UUID userId, UUID accountId);

    void deleteOwned(UUID userId, UUID accountId);
}
