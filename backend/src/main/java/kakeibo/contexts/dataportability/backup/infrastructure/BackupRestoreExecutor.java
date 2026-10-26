package kakeibo.contexts.dataportability.backup.infrastructure;

import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.BackupRestoreReportRebuildEvent;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.BudgetSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.CategorySnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetEntity;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Infrastructure component responsible for executing atomic database operations for clean and merge
 * restore strategies.
 */
@Component
public class BackupRestoreExecutor {

  private kakeibo.contexts.ledger.finance.application.FinancialBackupPort finance;

  /** Restores obligation references together with their Ledger identities. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  void finance(kakeibo.contexts.ledger.finance.application.FinancialBackupPort finance) {
    this.finance = finance;
  }

  @jakarta.persistence.PersistenceContext
  private jakarta.persistence.EntityManager restoreEntityManager;

  private final AccountJpaRepository accountRepo;
  private final CategoryJpaRepository categoryRepo;
  private final TransactionJpaRepository transactionRepo;
  private final BudgetJpaRepository budgetRepo;
  private final TransactionSourceRepository transactionSources;
  private final ApplicationEventPublisher applicationEvents;

  /** Constructs the restore executor with required JPA repositories. */
  public BackupRestoreExecutor(
      AccountJpaRepository accountRepo,
      CategoryJpaRepository categoryRepo,
      TransactionJpaRepository transactionRepo,
      BudgetJpaRepository budgetRepo,
      TransactionSourceRepository transactionSources) {
    this(accountRepo, categoryRepo, transactionRepo, budgetRepo, transactionSources, event -> {});
  }

  /**
   * Constructs the restore executor with required JPA repositories and in-transaction event
   * publisher for reporting snapshot synchronization.
   */
  @Autowired
  public BackupRestoreExecutor(
      AccountJpaRepository accountRepo,
      CategoryJpaRepository categoryRepo,
      TransactionJpaRepository transactionRepo,
      BudgetJpaRepository budgetRepo,
      TransactionSourceRepository transactionSources,
      ApplicationEventPublisher applicationEvents) {
    this.accountRepo = accountRepo;
    this.categoryRepo = categoryRepo;
    this.transactionRepo = transactionRepo;
    this.budgetRepo = budgetRepo;
    this.transactionSources = transactionSources;
    this.applicationEvents = applicationEvents != null ? applicationEvents : event -> {};
  }

  /**
   * Executes a CLEAN_RESTORE by purging existing data in strict foreign key order and recreating
   * exact snapshot records.
   */
  @Transactional
  public RestoreCommitResult executeCleanRestore(UUID userId, ParsedBackupArchive archive) {
    OffsetDateTime now = OffsetDateTime.now();

    if (finance != null) finance.clear(userId);

    // Step 1: Purge all existing user records in strict FK order
    budgetRepo.deleteByUserId(userId);
    transactionRepo.deleteByUserId(userId);
    categoryRepo.deleteByUserId(userId);
    accountRepo.deleteByUserId(userId);
    accountRepo.flush();
    if (restoreEntityManager != null) restoreEntityManager.clear();

    // Step 2: Re-insert accounts
    int accountsRestored = 0;
    for (AccountSnapshot s : archive.accounts()) {
      AccountEntity a = new AccountEntity();
      a.setId(s.id() != null ? s.id() : UuidCreator.getTimeOrderedEpoch());
      a.setUserId(userId);
      a.setName(s.name());
      a.setType(s.type());
      a.setCurrency(s.currency());
      a.setIcon(s.icon());
      a.setColor(s.color());
      a.setStartingBalance(s.startingBalance() != null ? s.startingBalance() : BigDecimal.ZERO);
      a.setStartingBalanceAt(s.startingBalanceAt());
      a.setCurrentBalance(s.currentBalance() != null ? s.currentBalance() : BigDecimal.ZERO);
      a.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
      a.setUpdatedAt(s.updatedAt() != null ? s.updatedAt() : now);
      a.setProvider(s.provider());
      a.setArchivedAt(s.archivedAt());
      accountRepo.save(a);
      accountsRestored++;
    }

    // Step 3: Re-insert categories (Pass 1: Insert records without self-referential parent to avoid
    // FK order conflicts)
    int categoriesRestored = 0;
    Map<UUID, CategoryEntity> restoredCategories = new HashMap<>();
    for (CategorySnapshot s : archive.categories()) {
      CategoryEntity c = new CategoryEntity();
      UUID catId = s.id() != null ? s.id() : UuidCreator.getTimeOrderedEpoch();
      c.setId(catId);
      c.setUserId(userId);
      c.setName(s.name());
      c.setType(s.type());
      c.setColor(s.color());
      c.setIcon(s.icon());
      c.setSortOrder(s.sortOrder());
      c.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
      c.setUpdatedAt(s.updatedAt() != null ? s.updatedAt() : now);
      CategoryEntity saved = categoryRepo.save(c);
      restoredCategories.put(catId, saved);
      categoriesRestored++;
    }

    // Step 3b: Set category parent references in Pass 2
    for (CategorySnapshot s : archive.categories()) {
      if (s.parentId() != null && restoredCategories.containsKey(s.parentId())) {
        CategoryEntity child = restoredCategories.get(s.id());
        if (child != null) {
          child.setParent(restoredCategories.get(s.parentId()));
          categoryRepo.save(child);
        }
      }
    }

    // Step 4: Re-insert transactions and collect affected calendar months
    int transactionsRestored = 0;
    Set<YearMonth> affectedMonths = new TreeSet<>();
    for (TransactionSnapshot s : archive.transactions()) {
      TransactionEntity t = new TransactionEntity();
      t.setId(s.id() != null ? s.id() : UuidCreator.getTimeOrderedEpoch());
      t.setUserId(userId);
      t.setType(s.type());
      t.setAmount(s.amount());
      t.setCurrency(s.currency());
      t.setTxnDate(s.txnDate());
      if (s.accountId() != null) {
        accountRepo.findById(s.accountId()).ifPresent(t::setAccount);
      }
      if (s.toAccountId() != null) {
        accountRepo.findById(s.toAccountId()).ifPresent(t::setToAccount);
      }
      if (s.categoryId() != null) {
        categoryRepo.findById(s.categoryId()).ifPresent(t::setCategory);
      }
      t.setCounterpartyName(s.counterpartyName());
      t.setNote(s.note());
      t.setPostingStatus(s.postingStatus() != null ? s.postingStatus() : "posted");
      t.setIdempotencyKey(s.idempotencyKey());
      t.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
      t.setUpdatedAt(
          s.updatedAt() != null ? s.updatedAt() : (s.createdAt() != null ? s.createdAt() : now));
      t.setOriginKind(s.originKind());
      t.setOriginAccountId(s.originAccountId());
      t.setOriginAccountName(s.originAccountName());
      t.setOriginTransferDirection(s.originTransferDirection());
      t.setOriginOperationId(s.originOperationId());
      t.setOriginConvertedAt(s.originConvertedAt());
      transactionRepo.save(t);
      if (s.source() != null) {
        transactionSources.upsert(t.getId(), s.source());
      }
      if (s.txnDate() != null) {
        affectedMonths.add(YearMonth.from(s.txnDate()));
      }
      transactionsRestored++;
    }

    // Step 5: Re-insert budgets
    int budgetsRestored = 0;
    for (BudgetSnapshot s : archive.budgets()) {
      BudgetEntity b = new BudgetEntity();
      b.setId(s.id() != null ? s.id() : UuidCreator.getTimeOrderedEpoch());
      b.setUserId(userId);
      if (s.categoryId() != null) {
        categoryRepo.findById(s.categoryId()).ifPresent(b::setCategory);
      }
      b.setAmount(s.amount());
      b.setPeriod(s.period() != null ? s.period() : "monthly");
      b.setStartDate(s.startDate());
      b.setEndDate(s.endDate());
      b.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
      b.setUpdatedAt(s.updatedAt() != null ? s.updatedAt() : now);
      budgetRepo.save(b);
      budgetsRestored++;
    }

    // Step 6: Purge any stale monthly reporting snapshots and rebuild restored transaction months
    applicationEvents.publishEvent(
        new BackupRestoreReportRebuildEvent(userId, true, Set.copyOf(affectedMonths)));

    if (finance != null) {
      transactionRepo.flush();
      finance.restore(
          userId,
          archive.finance(),
          archive.accounts().stream()
              .collect(java.util.stream.Collectors.toMap(AccountSnapshot::id, AccountSnapshot::id)),
          archive.transactions().stream()
              .collect(
                  java.util.stream.Collectors.toMap(
                      TransactionSnapshot::id, TransactionSnapshot::id)),
          archive.categories().stream()
              .collect(
                  java.util.stream.Collectors.toMap(CategorySnapshot::id, CategorySnapshot::id)));
    }
    return new RestoreCommitResult(
        accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
  }

  /**
   * Executes a MERGE restore by preserving existing records, remapping IDs, and inserting new
   * items.
   */
  @Transactional
  public RestoreCommitResult executeMergeRestore(UUID userId, ParsedBackupArchive archive) {
    if (finance != null) finance.validateMerge(userId, archive.finance());
    if (archive.finance().present() && restoreEntityManager != null) {
      restoreEntityManager
          .createQuery(
              "select a from AccountEntity a where a.userId=:user order by a.id",
              AccountEntity.class)
          .setParameter("user", userId)
          .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
          .getResultList();
    }
    OffsetDateTime now = OffsetDateTime.now();

    // Step 1: Identify accounts whose immutable source documents depend on the archived UUID.
    Set<UUID> sourceBackedAccountIds =
        sourceBackedAccountIds(archive.accounts(), archive.transactions());

    // Step 2: Map and create missing accounts. Source-backed accounts keep their UUID because the
    // deterministic Mongo document identity includes it; silently merging them would break reset
    // and deduplication.
    Map<String, AccountEntity> existingAccountsByName = new HashMap<>();
    for (AccountEntity a : accountRepo.findByUserId(userId)) {
      existingAccountsByName.put(a.getName().trim().toLowerCase(), a);
    }

    Map<UUID, UUID> accountIdMap = new HashMap<>();
    int accountsRestored = 0;
    for (AccountSnapshot s : archive.accounts()) {
      String key = s.name().trim().toLowerCase();
      if (existingAccountsByName.containsKey(key)) {
        AccountEntity existingAccount = existingAccountsByName.get(key);
        if (archive.finance().present()
            && (!java.util.Objects.equals(existingAccount.getType(), s.type())
                || !java.util.Objects.equals(existingAccount.getCurrency(), s.currency())))
          throw new IllegalArgumentException(
              "Unsafe financial account merge: type or currency mismatch");
        UUID existingId = existingAccount.getId();
        if (sourceBackedAccountIds.contains(s.id()) && !s.id().equals(existingId)) {
          throw new IllegalStateException(
              "SOURCE_ACCOUNT_REMAP_UNSAFE: source-backed account "
                  + s.id()
                  + " cannot be merged into "
                  + existingId
                  + "; restore it with its original identity");
        }
        accountIdMap.put(s.id(), existingId);
      } else {
        AccountEntity a = new AccountEntity();
        UUID newId =
            sourceBackedAccountIds.contains(s.id()) ? s.id() : UuidCreator.getTimeOrderedEpoch();
        a.setId(newId);
        a.setUserId(userId);
        a.setName(s.name());
        a.setType(s.type());
        a.setCurrency(s.currency());
        a.setIcon(s.icon());
        a.setColor(s.color());
        a.setStartingBalance(s.startingBalance() != null ? s.startingBalance() : BigDecimal.ZERO);
        a.setStartingBalanceAt(s.startingBalanceAt());
        a.setCurrentBalance(s.currentBalance() != null ? s.currentBalance() : BigDecimal.ZERO);
        a.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
        a.setUpdatedAt(s.updatedAt() != null ? s.updatedAt() : now);
        a.setProvider(s.provider());
        a.setArchivedAt(s.archivedAt());
        AccountEntity saved = accountRepo.save(a);
        existingAccountsByName.put(key, saved);
        accountIdMap.put(s.id(), newId);
        accountsRestored++;
      }
    }

    // Step 2: Map and create missing categories (Pass 1: Save base categories)
    Map<String, CategoryEntity> existingCategoriesByNameAndType = new HashMap<>();
    for (CategoryEntity c : categoryRepo.findByUserIdOrderBySortOrderAscNameAsc(userId)) {
      existingCategoriesByNameAndType.put(c.getName().trim().toLowerCase() + ":" + c.getType(), c);
    }

    Map<UUID, UUID> categoryIdMap = new HashMap<>();
    int categoriesRestored = 0;
    for (CategorySnapshot s : archive.categories()) {
      String key = s.name().trim().toLowerCase() + ":" + s.type();
      if (existingCategoriesByNameAndType.containsKey(key)) {
        categoryIdMap.put(s.id(), existingCategoriesByNameAndType.get(key).getId());
      } else {
        CategoryEntity c = new CategoryEntity();
        UUID newId = UuidCreator.getTimeOrderedEpoch();
        c.setId(newId);
        c.setUserId(userId);
        c.setName(s.name());
        c.setType(s.type());
        c.setColor(s.color());
        c.setIcon(s.icon());
        c.setSortOrder(s.sortOrder());
        c.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
        c.setUpdatedAt(s.updatedAt() != null ? s.updatedAt() : now);
        CategoryEntity saved = categoryRepo.save(c);
        existingCategoriesByNameAndType.put(key, saved);
        categoryIdMap.put(s.id(), newId);
        categoriesRestored++;
      }
    }

    // Step 2b: Link parent relationships for merged/created categories in Pass 2
    for (CategorySnapshot s : archive.categories()) {
      if (s.parentId() != null && categoryIdMap.containsKey(s.parentId())) {
        UUID effectiveId = categoryIdMap.get(s.id());
        UUID effectiveParentId = categoryIdMap.get(s.parentId());
        if (effectiveId != null
            && effectiveParentId != null
            && !effectiveId.equals(effectiveParentId)) {
          categoryRepo
              .findById(effectiveId)
              .ifPresent(
                  child -> {
                    if (child.getParent() == null) {
                      categoryRepo
                          .findById(effectiveParentId)
                          .ifPresent(
                              parent -> {
                                child.setParent(parent);
                                categoryRepo.save(child);
                              });
                    }
                  });
        }
      }
    }

    // Step 3: Insert non-duplicate transactions and collect affected calendar months
    Map<UUID, UUID> financialTransactionIds = new HashMap<>();
    int transactionsRestored = 0;
    Set<YearMonth> insertedMonths = new TreeSet<>();
    for (TransactionSnapshot s : archive.transactions()) {
      UUID mappedAccountId = s.accountId() != null ? accountIdMap.get(s.accountId()) : null;
      UUID mappedToAccountId = s.toAccountId() != null ? accountIdMap.get(s.toAccountId()) : null;
      UUID mappedCategoryId = s.categoryId() != null ? categoryIdMap.get(s.categoryId()) : null;

      if (mappedAccountId != null
          && transactionRepo.existsDuplicate(
              userId, mappedAccountId, s.txnDate(), s.amount(), s.note())) {
        if (archive.finance().present()) {
          var match =
              transactionRepo.findByUserId(userId).stream()
                  .filter(
                      t ->
                          t.getDeletedAt() == null
                              && t.getAccount().getId().equals(mappedAccountId)
                              && t.getTxnDate().equals(s.txnDate())
                              && t.getAmount().compareTo(s.amount()) == 0
                              && java.util.Objects.equals(t.getNote(), s.note())
                              && java.util.Objects.equals(t.getType(), s.type())
                              && java.util.Objects.equals(t.getCurrency(), s.currency())
                              && java.util.Objects.equals(
                                  t.getToAccount() == null ? null : t.getToAccount().getId(),
                                  mappedToAccountId)
                              && java.util.Objects.equals(
                                  t.getCategory() == null ? null : t.getCategory().getId(),
                                  mappedCategoryId)
                              && java.util.Objects.equals(
                                  t.getPostingStatus(),
                                  s.postingStatus() == null ? "posted" : s.postingStatus())
                              && java.util.Objects.equals(
                                  t.getCounterpartyName(), s.counterpartyName())
                              && java.util.Objects.equals(t.getOriginKind(), s.originKind()))
                  .findFirst()
                  .orElseThrow(
                      () -> new IllegalArgumentException("Unsafe financial transaction merge"));
          financialTransactionIds.put(s.id(), match.getId());
        }
        continue; // Skip duplicate
      }

      TransactionEntity t = new TransactionEntity();
      t.setId(UuidCreator.getTimeOrderedEpoch());
      t.setUserId(userId);
      t.setType(s.type());
      t.setAmount(s.amount());
      t.setCurrency(s.currency());
      t.setTxnDate(s.txnDate());
      if (mappedAccountId != null) {
        accountRepo.findById(mappedAccountId).ifPresent(t::setAccount);
      }
      if (mappedToAccountId != null) {
        accountRepo.findById(mappedToAccountId).ifPresent(t::setToAccount);
      }
      if (mappedCategoryId != null) {
        categoryRepo.findById(mappedCategoryId).ifPresent(t::setCategory);
      }
      t.setCounterpartyName(s.counterpartyName());
      t.setNote(s.note());
      t.setPostingStatus(s.postingStatus() != null ? s.postingStatus() : "posted");
      t.setIdempotencyKey(s.idempotencyKey());
      t.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
      t.setUpdatedAt(
          s.updatedAt() != null ? s.updatedAt() : (s.createdAt() != null ? s.createdAt() : now));
      t.setOriginKind(s.originKind());
      t.setOriginAccountId(s.originAccountId());
      t.setOriginAccountName(s.originAccountName());
      t.setOriginTransferDirection(s.originTransferDirection());
      t.setOriginOperationId(s.originOperationId());
      t.setOriginConvertedAt(s.originConvertedAt());
      transactionRepo.save(t);
      financialTransactionIds.put(s.id(), t.getId());
      if (s.source() != null
          && (s.source().sourceDocumentRef() == null
              || transactionSources
                  .findTransactionIdBySourceDocumentRef(s.source().sourceDocumentRef())
                  .isEmpty())) {
        transactionSources.upsert(t.getId(), s.source());
      }
      if (s.txnDate() != null) {
        insertedMonths.add(YearMonth.from(s.txnDate()));
      }
      transactionsRestored++;
    }

    // Step 4: Upsert budgets
    int budgetsRestored = 0;
    for (BudgetSnapshot s : archive.budgets()) {
      UUID mappedCategoryId = s.categoryId() != null ? categoryIdMap.get(s.categoryId()) : null;
      if (mappedCategoryId == null) {
        continue;
      }

      Optional<BudgetEntity> existingBudget =
          budgetRepo.findByUserIdAndCategoryIdAndStartDate(userId, mappedCategoryId, s.startDate());

      BudgetEntity b = existingBudget.orElseGet(BudgetEntity::new);
      if (b.getId() == null) {
        b.setId(UuidCreator.getTimeOrderedEpoch());
        b.setCreatedAt(now);
      }
      b.setUserId(userId);
      categoryRepo.findById(mappedCategoryId).ifPresent(b::setCategory);
      b.setAmount(s.amount());
      b.setPeriod(s.period() != null ? s.period() : "monthly");
      b.setStartDate(s.startDate());
      b.setEndDate(s.endDate());
      b.setUpdatedAt(now);
      budgetRepo.save(b);
      budgetsRestored++;
    }

    // Step 5: Rebuild monthly reporting snapshots for calendar months where transactions were added
    if (!insertedMonths.isEmpty()) {
      applicationEvents.publishEvent(
          new BackupRestoreReportRebuildEvent(userId, false, Set.copyOf(insertedMonths)));
    }

    if (finance != null) {
      transactionRepo.flush();
      if (archive.finance().present())
        rebuildMergedBalances(userId, Set.copyOf(accountIdMap.values()));
      finance.restore(
          userId, archive.finance(), accountIdMap, financialTransactionIds, categoryIdMap);
    }
    return new RestoreCommitResult(
        accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
  }

  /** Rebuilds imported finance balances under account locks from the canonical active Ledger. */
  private void rebuildMergedBalances(UUID user, Set<UUID> accountIds) {
    // Step 1: Start from the destination account's own baseline, never the archived projection.
    Map<UUID, AccountEntity> accounts = new HashMap<>();
    for (var account : accountRepo.findByUserId(user))
      if (accountIds.contains(account.getId())) {
        account.setCurrentBalance(
            account.getStartingBalance() == null ? BigDecimal.ZERO : account.getStartingBalance());
        accounts.put(account.getId(), account);
      }
    // Step 2: Apply each active entry and both sides of transfers exactly once.
    for (var transaction : transactionRepo.findByUserId(user))
      if (transaction.getDeletedAt() == null) {
        var type =
            kakeibo.contexts.ledger.transaction.domain.TransactionType.fromString(
                transaction.getType());
        BigDecimal delta =
            switch (type) {
              case INCOME, OPENING_BALANCE, ADJUSTMENT, LOAN_DRAWDOWN, LOAN_COLLECTION ->
                  transaction.getAmount();
              case EXPENSE, TRANSFER, LOAN_LENDING, LOAN_REPAYMENT ->
                  transaction.getAmount().negate();
            };
        var from = accounts.get(transaction.getAccount().getId());
        if (from != null) from.setCurrentBalance(from.getCurrentBalance().add(delta));
        if (type == kakeibo.contexts.ledger.transaction.domain.TransactionType.TRANSFER
            && transaction.getToAccount() != null) {
          var to = accounts.get(transaction.getToAccount().getId());
          if (to != null) to.setCurrentBalance(to.getCurrentBalance().add(transaction.getAmount()));
        }
      }
    accountRepo.saveAll(accounts.values());
    accountRepo.flush();
  }

  /**
   * Finds archive account IDs referenced by immutable imported provenance.
   *
   * <p>Legacy provenance without a provider account reference inherits the transaction account ID.
   * An explicit reference identifies the original import account, which can differ from the current
   * transaction account after a supported flexible-mode move. Both identities must belong to the
   * archive.
   */
  private Set<UUID> sourceBackedAccountIds(
      List<AccountSnapshot> accounts, List<TransactionSnapshot> transactions) {
    Set<UUID> archivedAccountIds =
        accounts.stream()
            .map(AccountSnapshot::id)
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.toSet());
    Set<UUID> accountIds = new HashSet<>();
    for (TransactionSnapshot transaction : transactions) {
      TransactionSource source = transaction.source();
      if (source == null || source.providerCode() == null || source.sourceDocumentRef() == null) {
        continue;
      }
      UUID transactionAccountId = transaction.accountId();
      if (transactionAccountId == null) {
        throw new IllegalStateException(
            "SOURCE_ACCOUNT_ID_MISMATCH: Mongo provenance requires a transaction account");
      }
      if (!archivedAccountIds.contains(transactionAccountId)) {
        throw new IllegalStateException(
            "SOURCE_ACCOUNT_MISSING: transaction account "
                + transactionAccountId
                + " is absent from the archive");
      }
      if (source.providerAccountRef() != null) {
        UUID providerAccountId;
        try {
          providerAccountId = UUID.fromString(source.providerAccountRef());
        } catch (IllegalArgumentException ex) {
          throw new IllegalStateException(
              "SOURCE_ACCOUNT_ID_MISMATCH: invalid provider account reference "
                  + source.providerAccountRef(),
              ex);
        }
        if (!archivedAccountIds.contains(providerAccountId)) {
          throw new IllegalStateException(
              "SOURCE_ACCOUNT_MISSING: provider account "
                  + providerAccountId
                  + " is absent from the archive");
        }
        accountIds.add(providerAccountId);
      } else {
        accountIds.add(transactionAccountId);
      }
    }
    return accountIds;
  }
}
