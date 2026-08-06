package kakeibo.contexts.accounts.infrastructure;

import kakeibo.contexts.accounts.domain.AccountType;
import kakeibo.contexts.accounts.domain.WalletAccount;
import kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import kakeibo.sharedkernel.domain.Currency;

public final class WalletAccountMapper {

  private WalletAccountMapper() {}

  public static WalletAccount toDomain(AccountEntity entity) {
    return new WalletAccount(
        entity.getId(),
        entity.getUser().getId(),
        entity.getName(),
        AccountType.of(entity.getType()),
        Currency.of(entity.getCurrency()),
        entity.getIcon(),
        entity.getColor(),
        entity.getStartingBalance(),
        entity.getStartingBalanceAt(),
        entity.getCurrentBalance(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }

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
  }
}
