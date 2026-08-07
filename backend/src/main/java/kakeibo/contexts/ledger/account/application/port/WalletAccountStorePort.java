package kakeibo.contexts.ledger.account.application.port;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.domain.Currency;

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

  boolean hasTransactions(UUID userId, UUID accountId);

  long purgeSoftDeletedTransactions(UUID userId, UUID accountId);

  void deleteOwned(UUID userId, UUID accountId);
}
