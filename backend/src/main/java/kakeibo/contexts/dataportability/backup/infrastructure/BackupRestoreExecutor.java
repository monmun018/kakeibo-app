package kakeibo.contexts.dataportability.backup.infrastructure;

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
import kakeibo.platform.id.UuidGenerator;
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

    // Persisted lowercase posting-status value used when a backup snapshot omits postingStatus.
    private static final String DEFAULT_POSTING_STATUS = "posted";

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

        // Step 1: Purge all existing user records in strict FK order
        purgeUserLedgerData(userId);

        // Step 2: Re-insert accounts
        int accountsRestored = restoreCleanAccounts(userId, archive.accounts(), now);

        // Step 3: Re-insert categories in two passes to preserve self-referential parent links
        int categoriesRestored = restoreCleanCategories(userId, archive.categories(), now);

        // Step 4: Re-insert transactions and collect affected calendar months
        Set<YearMonth> affectedMonths = new TreeSet<>();
        int transactionsRestored =
                restoreCleanTransactions(userId, archive.transactions(), now, affectedMonths);

        // Step 5: Re-insert budgets
        int budgetsRestored = restoreCleanBudgets(userId, archive.budgets(), now);

        // Step 6: Purge any stale monthly reporting snapshots and rebuild restored transaction months
        applicationEvents.publishEvent(
                new BackupRestoreReportRebuildEvent(userId, true, Set.copyOf(affectedMonths)));

        return new RestoreCommitResult(
                accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
    }

    private void purgeUserLedgerData(UUID userId) {
        budgetRepo.deleteByUserId(userId);
        transactionRepo.deleteByUserId(userId);
        categoryRepo.deleteByUserId(userId);
        accountRepo.deleteByUserId(userId);
    }

    private int restoreCleanAccounts(
            UUID userId, List<AccountSnapshot> accounts, OffsetDateTime now) {
        int accountsRestored = 0;
        for (AccountSnapshot s : accounts) {
            AccountEntity a = new AccountEntity();
            a.setId(s.id() != null ? s.id() : UuidGenerator.nextUuid());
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
        return accountsRestored;
    }

    private int restoreCleanCategories(
            UUID userId, List<CategorySnapshot> categories, OffsetDateTime now) {
        int categoriesRestored = 0;
        Map<UUID, CategoryEntity> restoredCategories = new HashMap<>();
        for (CategorySnapshot s : categories) {
            CategoryEntity c = new CategoryEntity();
            UUID catId = s.id() != null ? s.id() : UuidGenerator.nextUuid();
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

        for (CategorySnapshot s : categories) {
            if (s.parentId() != null && restoredCategories.containsKey(s.parentId())) {
                CategoryEntity child = restoredCategories.get(s.id());
                if (child != null) {
                    child.setParent(restoredCategories.get(s.parentId()));
                    categoryRepo.save(child);
                }
            }
        }
        return categoriesRestored;
    }

    private int restoreCleanTransactions(
            UUID userId,
            List<TransactionSnapshot> transactions,
            OffsetDateTime now,
            Set<YearMonth> affectedMonths) {
        int transactionsRestored = 0;
        for (TransactionSnapshot s : transactions) {
            TransactionEntity t = new TransactionEntity();
            t.setId(s.id() != null ? s.id() : UuidGenerator.nextUuid());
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
            t.setPostingStatus(
                    s.postingStatus() != null ? s.postingStatus() : DEFAULT_POSTING_STATUS);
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
        return transactionsRestored;
    }

    private int restoreCleanBudgets(
            UUID userId, List<BudgetSnapshot> budgets, OffsetDateTime now) {
        int budgetsRestored = 0;
        for (BudgetSnapshot s : budgets) {
            BudgetEntity b = new BudgetEntity();
            b.setId(s.id() != null ? s.id() : UuidGenerator.nextUuid());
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
        return budgetsRestored;
    }

    /**
     * Executes a MERGE restore by preserving existing records, remapping IDs, and inserting new
     * items.
     */
    @Transactional
    public RestoreCommitResult executeMergeRestore(UUID userId, ParsedBackupArchive archive) {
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
                UUID existingId = existingAccountsByName.get(key).getId();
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
                UUID newId = sourceBackedAccountIds.contains(s.id()) ? s.id() : UuidGenerator.nextUuid();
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
                UUID newId = UuidGenerator.nextUuid();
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
        int transactionsRestored = 0;
        Set<YearMonth> insertedMonths = new TreeSet<>();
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
            t.setId(UuidGenerator.nextUuid());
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
            t.setPostingStatus(
                    s.postingStatus() != null ? s.postingStatus() : DEFAULT_POSTING_STATUS);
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
                b.setId(UuidGenerator.nextUuid());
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

        return new RestoreCommitResult(
                accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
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
