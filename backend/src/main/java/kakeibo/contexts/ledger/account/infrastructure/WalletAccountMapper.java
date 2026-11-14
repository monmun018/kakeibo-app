package kakeibo.contexts.ledger.account.infrastructure;

import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.sharedkernel.domain.Currency;

/** Maps between {@link AccountEntity} persistence records and {@link WalletAccount} domain models. */
public final class WalletAccountMapper {

    private WalletAccountMapper() {}

    /** Converts a non-null persisted {@link AccountEntity} into a {@link WalletAccount} domain record. */
    public static WalletAccount toDomain(AccountEntity entity) {
        return new WalletAccount(
                entity.getId(),
                entity.getUserId(),
                entity.getName(),
                AccountType.of(entity.getType()),
                Currency.of(entity.getCurrency()),
                entity.getIcon(),
                entity.getColor(),
                entity.getStartingBalance(),
                entity.getStartingBalanceAt(),
                entity.getCurrentBalance(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getProvider(),
                entity.getArchivedAt());
    }

    /**
     * Copies mutable domain attributes from {@code walletAccount} onto {@code entity}, preserving
     * existing identity and {@code createdAt} metadata on the entity.
     */
    public static void copyToEntity(WalletAccount walletAccount, AccountEntity entity) {
        entity.setName(walletAccount.name());
        entity.setType(walletAccount.type().value());
        entity.setCurrency(walletAccount.currency().code());
        entity.setIcon(walletAccount.icon());
        entity.setColor(walletAccount.color());
        entity.setStartingBalance(walletAccount.startingBalance());
        entity.setStartingBalanceAt(walletAccount.startingBalanceAt());
        entity.setCurrentBalance(walletAccount.currentBalance());
        entity.setUpdatedAt(walletAccount.updatedAt());
        entity.setProvider(walletAccount.provider());
        entity.setArchivedAt(walletAccount.archivedAt());
    }
}
