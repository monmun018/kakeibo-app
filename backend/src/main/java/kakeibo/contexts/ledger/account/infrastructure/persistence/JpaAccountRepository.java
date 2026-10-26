package kakeibo.contexts.ledger.account.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.account.infrastructure.WalletAccountMapper;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Implements account aggregate persistence with JPA and Ledger ownership filters. */
@Repository
public class JpaAccountRepository implements AccountRepository {
  private org.springframework.context.ApplicationEventPublisher mutationEvents = event -> {};

  /** Installs guards at the repository boundary used by every account command. */
  @org.springframework.beans.factory.annotation.Autowired
  void mutationEvents(org.springframework.context.ApplicationEventPublisher events) {
    this.mutationEvents = events;
  }

  private final EntityManager entityManager;
  private final AccountJpaRepository accounts;

  /** Creates the JPA-backed account repository. */
  public JpaAccountRepository(EntityManager entityManager, AccountJpaRepository accounts) {
    this.entityManager = entityManager;
    this.accounts = accounts;
  }

  @Override
  @Transactional
  public WalletAccount create(WalletAccount account) {
    AccountEntity entity = new AccountEntity();
    copyAll(account, entity);
    entityManager.persist(entity);
    return WalletAccountMapper.toDomain(entity);
  }

  @Override
  @Transactional(readOnly = true)
  public WalletAccount requireOwned(UUID userId, UUID accountId) {
    AccountEntity entity = requireEntity(accountId);
    if (!entity.getUserId().equals(userId)) {
      throw new NotFoundException("Account not found");
    }
    return WalletAccountMapper.toDomain(entity);
  }

  @Override
  @Transactional(readOnly = true)
  public java.util.Optional<WalletAccount> findOwned(UUID userId, UUID accountId) {
    return accounts.findByIdAndUserId(accountId, userId).map(WalletAccountMapper::toDomain);
  }

  @Override
  @Transactional(readOnly = true)
  public WalletAccount requireById(UUID accountId) {
    return WalletAccountMapper.toDomain(requireEntity(accountId));
  }

  @Override
  @Transactional(readOnly = true)
  public List<WalletAccount> findByUserId(UUID userId) {
    return accounts.findByUserId(userId).stream().map(WalletAccountMapper::toDomain).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<WalletAccount> findByUserIdAndStatus(UUID userId, String status) {
    List<AccountEntity> entities;
    if ("active".equalsIgnoreCase(status)) {
      entities = accounts.findByUserIdAndArchivedAtIsNull(userId);
    } else if ("archived".equalsIgnoreCase(status)) {
      entities = accounts.findByUserIdAndArchivedAtIsNotNull(userId);
    } else {
      entities = accounts.findByUserId(userId);
    }
    return entities.stream().map(WalletAccountMapper::toDomain).toList();
  }

  @Override
  @Transactional
  public WalletAccount save(WalletAccount account) {
    AccountEntity entity = requireEntity(account.id());
    mutationEvents.publishEvent(
        new kakeibo.contexts.ledger.account.application.AccountMetadataChanging(
            account.userId(),
            account.id(),
            entity.getType(),
            account.type().value(),
            entity.getCurrency(),
            account.currency().code(),
            entity.getStartingBalance(),
            account.startingBalance()));
    WalletAccountMapper.copyToEntity(account, entity);
    return WalletAccountMapper.toDomain(accounts.save(entity));
  }

  @Override
  @Transactional
  public void lockAccountsForUpdate(UUID userId, List<UUID> accountIds) {
    if (accountIds == null || accountIds.isEmpty()) {
      return;
    }
    List<UUID> sortedIds = accountIds.stream().sorted().distinct().toList();
    List<?> lockedIds =
        entityManager
            .createNativeQuery(
                "SELECT id FROM accounts WHERE user_id = :userId AND id IN (:ids) ORDER BY id FOR UPDATE")
            .setParameter("userId", userId)
            .setParameter("ids", sortedIds)
            .getResultList();
    for (Object rawId : lockedIds) {
      AccountEntity entity = entityManager.find(AccountEntity.class, rawId);
      if (entity != null) {
        entityManager.refresh(entity, LockModeType.PESSIMISTIC_WRITE);
      }
    }
  }

  @Override
  @Transactional
  public void deleteOwned(UUID userId, UUID accountId) {
    AccountEntity entity = requireEntity(accountId);
    if (!entity.getUserId().equals(userId)) {
      throw new NotFoundException("Account not found");
    }
    accounts.delete(entity);
  }

  /** Resolves the persistence row or raises the stable account-not-found contract. */
  private AccountEntity requireEntity(UUID accountId) {
    return accounts
        .findById(accountId)
        .orElseThrow(() -> new NotFoundException("Account not found"));
  }

  /** Copies every account field when inserting a new aggregate. */
  private void copyAll(WalletAccount account, AccountEntity entity) {
    entity.setUserId(account.userId());
    entity.setCreatedAt(account.createdAt());
    WalletAccountMapper.copyToEntity(account, entity);
  }
}
