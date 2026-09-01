package kakeibo.contexts.dataportability.backup.infrastructure;

import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.BudgetSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.CategorySnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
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
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Infrastructure component responsible for executing atomic database operations for clean and merge
 * restore strategies.
 */
@Component
public class BackupRestoreExecutor {

  private final AccountJpaRepository accountRepo;
  private final CategoryJpaRepository categoryRepo;
  private final TransactionJpaRepository transactionRepo;
  private final BudgetJpaRepository budgetRepo;
  private final BankSourceRegistryPort sourceRegistry;
  private final TransactionSourceRepository transactionSources;

  /** Constructs the restore executor with required JPA repositories. */
  public BackupRestoreExecutor(
      AccountJpaRepository accountRepo,
      CategoryJpaRepository categoryRepo,
      TransactionJpaRepository transactionRepo,
      BudgetJpaRepository budgetRepo,
      BankSourceRegistryPort sourceRegistry,
      TransactionSourceRepository transactionSources) {
    this.accountRepo = accountRepo;
    this.categoryRepo = categoryRepo;
    this.transactionRepo = transactionRepo;
    this.budgetRepo = budgetRepo;
    this.sourceRegistry = sourceRegistry;
    this.transactionSources = transactionSources;
  }

  /**
   * Executes a CLEAN_RESTORE by purging existing data in strict foreign key order and recreating
   * exact snapshot records.
   */
  @Transactional
  public RestoreCommitResult executeCleanRestore(UUID userId, ParsedBackupArchive archive) {
    OffsetDateTime now = OffsetDateTime.now();

    // Mongo is authoritative for import dedupe. Defer purge until after PostgreSQL commits, so
    // any SQL rollback leaves existing source documents intact.
    List<String> preservedSourceDocumentRefs =
        archive.transactions().stream()
            .map(TransactionSnapshot::source)
            .filter(Objects::nonNull)
            .map(source -> source.sourceDocumentRef())
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              sourceRegistry.purgeByUserIdExcept(userId, preservedSourceDocumentRefs);
            }
          });
    } else {
      sourceRegistry.purgeByUserIdExcept(userId, preservedSourceDocumentRefs);
    }

    // Step 1: Purge all existing user records in strict FK order
    budgetRepo.deleteByUserId(userId);
    transactionRepo.deleteByUserId(userId);
    categoryRepo.deleteByUserId(userId);
    accountRepo.deleteByUserId(userId);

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

    // Step 4: Re-insert transactions
    int transactionsRestored = 0;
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
      transactionRepo.save(t);
      if (s.source() != null) {
        transactionSources.upsert(t.getId(), s.source());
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

    return new RestoreCommitResult(
        accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
  }

  /**
   * Executes a MERGE restore by preserving existing records, remapping IDs, and inserting new
   * items.
   */
  @Transactional
  public RestoreCommitResult executeMergeRestore(UUID userId, ParsedBackupArchive archive) {
    OffsetDateTime now = OffsetDateTime.now();

    // Step 1: Map and create missing accounts
    Map<String, AccountEntity> existingAccountsByName = new HashMap<>();
    for (AccountEntity a : accountRepo.findByUserId(userId)) {
      existingAccountsByName.put(a.getName().trim().toLowerCase(), a);
    }

    Map<UUID, UUID> accountIdMap = new HashMap<>();
    int accountsRestored = 0;
    for (AccountSnapshot s : archive.accounts()) {
      String key = s.name().trim().toLowerCase();
      if (existingAccountsByName.containsKey(key)) {
        accountIdMap.put(s.id(), existingAccountsByName.get(key).getId());
      } else {
        AccountEntity a = new AccountEntity();
        UUID newId = UuidCreator.getTimeOrderedEpoch();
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

    // Step 3: Insert non-duplicate transactions
    int transactionsRestored = 0;
    for (TransactionSnapshot s : archive.transactions()) {
      UUID mappedAccountId = s.accountId() != null ? accountIdMap.get(s.accountId()) : null;
      UUID mappedToAccountId = s.toAccountId() != null ? accountIdMap.get(s.toAccountId()) : null;
      UUID mappedCategoryId = s.categoryId() != null ? categoryIdMap.get(s.categoryId()) : null;

      if (mappedAccountId != null
          && transactionRepo.existsDuplicate(
              userId, mappedAccountId, s.txnDate(), s.amount(), s.note())) {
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
      transactionRepo.save(t);
      if (s.source() != null
          && (s.source().sourceDocumentRef() == null
              || transactionSources
                  .findTransactionIdBySourceDocumentRef(s.source().sourceDocumentRef())
                  .isEmpty())) {
        TransactionSource effectiveSource = s.source();
        if (effectiveSource.providerAccountRef() != null) {
          try {
            UUID oldAccId = UUID.fromString(effectiveSource.providerAccountRef());
            if (accountIdMap.containsKey(oldAccId)) {
              UUID remappedAccId = accountIdMap.get(oldAccId);
              effectiveSource =
                  new TransactionSource(
                      effectiveSource.sourceType(),
                      effectiveSource.provider(),
                      remappedAccId.toString(),
                      effectiveSource.providerTransactionId(),
                      effectiveSource.providerPendingId(),
                      effectiveSource.importSessionId(),
                      effectiveSource.sourceFileHash(),
                      effectiveSource.sourceRowHash(),
                      effectiveSource.dedupeKey(),
                      effectiveSource.rawPayloadJson(),
                      effectiveSource.firstSeenAt(),
                      effectiveSource.lastSeenAt(),
                      effectiveSource.providerCode(),
                      effectiveSource.sourceDocumentRef(),
                      effectiveSource.sourceMode());
            }
          } catch (IllegalArgumentException ignored) {
          }
        }
        transactionSources.upsert(t.getId(), effectiveSource);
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

    // Step 5: Remap account ownership in Mongo source registry on commit
    Runnable mongoRemap =
        () -> {
          for (Map.Entry<UUID, UUID> entry : accountIdMap.entrySet()) {
            if (!entry.getKey().equals(entry.getValue())) {
              sourceRegistry.remapAccountId(userId, entry.getKey(), entry.getValue());
            }
          }
        };
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              mongoRemap.run();
            }
          });
    } else {
      mongoRemap.run();
    }

    return new RestoreCommitResult(
        accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
  }
}
