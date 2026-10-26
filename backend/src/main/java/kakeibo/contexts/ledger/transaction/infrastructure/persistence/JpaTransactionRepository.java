package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.TransactionRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Maps transaction aggregates to their JPA rows without owning workflow side effects. */
@Repository
public class JpaTransactionRepository implements TransactionRepository {
  private org.springframework.context.ApplicationEventPublisher mutationEvents = event -> {};

  /**
   * Installs synchronous mutation guards while preserving direct repository construction in tests.
   */
  @org.springframework.beans.factory.annotation.Autowired
  void mutationEvents(org.springframework.context.ApplicationEventPublisher publisher) {
    this.mutationEvents = publisher;
  }

  private final EntityManager entityManager;
  private final TransactionJpaRepository transactions;
  private final AccountJpaRepository accounts;
  private final CategoryJpaRepository categories;

  /** Creates the aggregate repository with direct access to required relationship rows. */
  public JpaTransactionRepository(
      EntityManager entityManager,
      TransactionJpaRepository transactions,
      AccountJpaRepository accounts,
      CategoryJpaRepository categories) {
    this.entityManager = entityManager;
    this.transactions = transactions;
    this.accounts = accounts;
    this.categories = categories;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public Transaction save(Transaction transaction) {
    mutationEvents.publishEvent(
        new kakeibo.contexts.ledger.transaction.application.TransactionChanging(
            transaction.userId(),
            transaction.id(),
            transaction.accountId(),
            transaction.toAccountId(),
            transaction.transactionDate(),
            transaction.type()));
    TransactionEntity entity = transactions.findById(transaction.id()).orElse(null);
    if (entity == null) {
      entity = new TransactionEntity();
      entity.setId(transaction.id());
      copy(transaction, entity);
      entityManager.persist(entity);
    } else {
      copy(transaction, entity);
      transactions.save(entity);
    }
    return transaction;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public Optional<Transaction> findActive(UUID userId, UUID transactionId) {
    return transactions
        .findByIdAndUserIdAndDeletedAtIsNull(transactionId, userId)
        .map(this::toDomain);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public Optional<Transaction> findByIdempotencyKey(UUID userId, String idempotencyKey) {
    return transactions.findByUserIdAndIdempotencyKey(userId, idempotencyKey).map(this::toDomain);
  }

  /** Copies every aggregate field and resolves JPA relationships for insert and update paths. */
  private void copy(Transaction source, TransactionEntity target) {
    target.setUserId(source.userId());
    target.setAccount(accountRef(source.accountId()));
    target.setToAccount(source.toAccountId() == null ? null : accountRef(source.toAccountId()));
    target.setCategory(source.categoryId() == null ? null : categoryRef(source.categoryId()));
    target.setType(TransactionTypeMapper.toStorage(source.type()));
    target.setAmount(source.money().amount());
    target.setCurrency(source.money().currency().code());
    target.setTxnDate(source.transactionDate());
    target.setCounterpartyName(source.counterpartyName());
    target.setNote(source.note());
    target.setPostingStatus(PostingStatusMapper.toStorage(source.postingStatus()));
    target.setUserEdited(source.userEdited());
    target.setIdempotencyKey(source.idempotencyKey());
    target.setCreatedAt(source.createdAt());
    target.setUpdatedAt(source.updatedAt());
    target.setDeletedAt(source.deletedAt());
    target.setOriginKind(source.originKind());
    target.setOriginAccountId(source.originAccountId());
    target.setOriginAccountName(source.originAccountName());
    target.setOriginTransferDirection(source.originTransferDirection());
    target.setOriginOperationId(source.originOperationId());
    target.setOriginConvertedAt(source.originConvertedAt());
  }

  /**
   * Reconstitutes the aggregate with account currencies and category direction from relationships.
   */
  private Transaction toDomain(TransactionEntity entity) {
    AccountEntity account = entity.getAccount();
    AccountEntity toAccount = entity.getToAccount();
    CategoryEntity category = entity.getCategory();
    return Transaction.reconstitute(
        entity.getId(),
        entity.getUserId(),
        account.getId(),
        Currency.of(account.getCurrency()),
        toAccount == null ? null : toAccount.getId(),
        toAccount == null ? null : Currency.of(toAccount.getCurrency()),
        category == null ? null : category.getId(),
        category == null ? null : CategoryType.of(category.getType()),
        TransactionTypeMapper.toDomain(entity.getType()),
        new Money(entity.getAmount(), Currency.of(entity.getCurrency())),
        entity.getTxnDate(),
        entity.getCounterpartyName(),
        entity.getNote(),
        PostingStatusMapper.toDomain(entity.getPostingStatus()),
        entity.isUserEdited(),
        entity.getIdempotencyKey(),
        entity.getCreatedAt(),
        entity.getUpdatedAt(),
        entity.getDeletedAt(),
        entity.getOriginKind(),
        entity.getOriginAccountId(),
        entity.getOriginAccountName(),
        entity.getOriginTransferDirection(),
        entity.getOriginOperationId(),
        entity.getOriginConvertedAt());
  }

  /** Resolves the required primary or counter account relationship. */
  private AccountEntity accountRef(UUID accountId) {
    return accounts
        .findById(accountId)
        .orElseThrow(() -> new NotFoundException("Account not found"));
  }

  /** Resolves an optional category relationship once the aggregate carries its identity. */
  private CategoryEntity categoryRef(UUID categoryId) {
    return categories
        .findById(categoryId)
        .orElseThrow(() -> new NotFoundException("Category not found"));
  }
}
