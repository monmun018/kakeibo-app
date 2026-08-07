package kakeibo.contexts.ledger.account.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.port.WalletAccountStorePort;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class WalletAccountPersistenceAdapter implements WalletAccountStorePort {

  private final AccountRepository accountRepository;
  private final TransactionRepository transactionRepository;

  public WalletAccountPersistenceAdapter(
      AccountRepository accountRepository, TransactionRepository transactionRepository) {
    this.accountRepository = accountRepository;
    this.transactionRepository = transactionRepository;
  }

  @Transactional
  public WalletAccount create(
      UUID userId,
      String name,
      AccountType type,
      Currency currency,
      String icon,
      String color,
      OffsetDateTime now) {
    AccountEntity entity = new AccountEntity();
    entity.setUserId(userId);
    entity.setName(name);
    entity.setType(type.value());
    entity.setCurrency(currency.code());
    entity.setIcon(icon);
    entity.setColor(color);
    entity.setStartingBalance(BigDecimal.ZERO);
    entity.setStartingBalanceAt(LocalDate.now());
    entity.setCurrentBalance(BigDecimal.ZERO);
    entity.setCreatedAt(now);
    entity.setUpdatedAt(now);
    return WalletAccountMapper.toDomain(accountRepository.save(entity));
  }

  @Transactional(readOnly = true)
  public WalletAccount requireOwned(UUID userId, UUID accountId) {
    AccountEntity entity =
        accountRepository
            .findById(accountId)
            .orElseThrow(() -> new NotFoundException("Account not found"));
    if (!entity.getUserId().equals(userId)) {
      throw new NotFoundException("Account not found");
    }
    return WalletAccountMapper.toDomain(entity);
  }

  @Transactional(readOnly = true)
  public WalletAccount requireById(UUID accountId) {
    return accountRepository
        .findById(accountId)
        .map(WalletAccountMapper::toDomain)
        .orElseThrow(() -> new NotFoundException("Account not found"));
  }

  @Transactional(readOnly = true)
  public List<WalletAccount> listByUser(UUID userId) {
    return accountRepository.findByUserId(userId).stream()
        .map(WalletAccountMapper::toDomain)
        .toList();
  }

  @Transactional
  public WalletAccount save(WalletAccount walletAccount) {
    AccountEntity entity =
        accountRepository
            .findById(walletAccount.id())
            .orElseThrow(() -> new NotFoundException("Account not found"));
    WalletAccountMapper.copyToEntity(walletAccount, entity);
    return WalletAccountMapper.toDomain(accountRepository.save(entity));
  }

  @Transactional(readOnly = true)
  public boolean hasTransactions(UUID userId, UUID accountId) {
    return transactionRepository.existsActiveByUserIdAndAccountId(userId, accountId);
  }

  @Transactional
  public long purgeSoftDeletedTransactions(UUID userId, UUID accountId) {
    return transactionRepository.deleteSoftDeletedByUserIdAndAccountId(userId, accountId);
  }

  @Transactional
  public void deleteOwned(UUID userId, UUID accountId) {
    AccountEntity entity =
        accountRepository
            .findById(accountId)
            .orElseThrow(() -> new NotFoundException("Account not found"));
    if (!entity.getUserId().equals(userId)) {
      throw new NotFoundException("Account not found");
    }
    accountRepository.delete(entity);
  }
}
