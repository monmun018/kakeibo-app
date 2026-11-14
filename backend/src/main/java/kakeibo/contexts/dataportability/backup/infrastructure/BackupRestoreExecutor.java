package kakeibo.contexts.dataportability.backup.infrastructure;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.BackupRestoreReportRebuildEvent;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreTargetConflictException;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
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
    private static final String TYPE_TRANSFER = "transfer";
    private static final int ID_CONFLICT_BATCH_SIZE = 500;

    private final AccountJpaRepository accountRepo;
    private final CategoryJpaRepository categoryRepo;
    private final TransactionJpaRepository transactionRepo;
    private final BudgetJpaRepository budgetRepo;
    private final TransactionSourceRepository transactionSources;
    private final ApplicationEventPublisher applicationEvents;
    private final EntityManager entityManager;

    /** Constructs the restore executor with required JPA repositories. */
    public BackupRestoreExecutor(
            AccountJpaRepository accountRepo,
            CategoryJpaRepository categoryRepo,
            TransactionJpaRepository transactionRepo,
            BudgetJpaRepository budgetRepo,
            TransactionSourceRepository transactionSources) {
        this(
                accountRepo,
                categoryRepo,
                transactionRepo,
                budgetRepo,
                transactionSources,
                event -> {},
                null);
    }

    /**
     * Constructs the restore executor with required JPA repositories and in-transaction event
     * publisher for unit tests.
     */
    public BackupRestoreExecutor(
            AccountJpaRepository accountRepo,
            CategoryJpaRepository categoryRepo,
            TransactionJpaRepository transactionRepo,
            BudgetJpaRepository budgetRepo,
            TransactionSourceRepository transactionSources,
            ApplicationEventPublisher applicationEvents) {
        this(
                accountRepo,
                categoryRepo,
                transactionRepo,
                budgetRepo,
                transactionSources,
                applicationEvents,
                null);
    }

    /**
     * Constructs the restore executor with required JPA repositories, in-transaction event
     * publisher, and persistence context manager for bulk purge/insert lifecycle control.
     */
    @Autowired
    public BackupRestoreExecutor(
            AccountJpaRepository accountRepo,
            CategoryJpaRepository categoryRepo,
            TransactionJpaRepository transactionRepo,
            BudgetJpaRepository budgetRepo,
            TransactionSourceRepository transactionSources,
            ApplicationEventPublisher applicationEvents,
            EntityManager entityManager) {
        this.accountRepo = accountRepo;
        this.categoryRepo = categoryRepo;
        this.transactionRepo = transactionRepo;
        this.budgetRepo = budgetRepo;
        this.transactionSources = transactionSources;
        this.applicationEvents = applicationEvents != null ? applicationEvents : event -> {};
        this.entityManager = entityManager;
    }

    /**
     * Executes a CLEAN_RESTORE by verifying target integrity, purging existing data in strict
     * foreign key order via bulk delete, and recreating exact snapshot records.
     */
    @Transactional
    public RestoreCommitResult executeCleanRestore(UUID userId, ParsedBackupArchive archive) {
        OffsetDateTime now = OffsetDateTime.now();

        // Step 1: Verify preserved UUIDs do not collide with records owned by another user
        checkCleanPreservedIdConflicts(userId, archive);

        // Step 2: Fail fast with 409 if receipt postings or CSV sessions block ledger purge
        checkCleanBlockingDependencies(userId);

        // Step 3: Transition linked confirmed mail candidates to DEFERRED before purge clears FKs
        deferLinkedMailCandidates(userId, now);

        // Step 4: Purge all existing user records via bulk SQL deletes and clear persistence context
        purgeUserLedgerData(userId);

        // Step 5: Re-insert accounts preserving snapshot UUIDs
        Map<UUID, AccountEntity> restoredAccountsById = new HashMap<>();
        int accountsRestored =
                restoreCleanAccounts(userId, archive.accounts(), now, restoredAccountsById);

        // Step 6: Re-insert categories in two passes to preserve self-referential parent links
        Map<UUID, CategoryEntity> restoredCategoriesById = new HashMap<>();
        int categoriesRestored =
                restoreCleanCategories(userId, archive.categories(), now, restoredCategoriesById);

        // Step 7: Re-insert transactions using resolved entity references and collect affected months
        Set<YearMonth> affectedMonths = new TreeSet<>();
        int transactionsRestored =
                restoreCleanTransactions(
                        userId,
                        archive.transactions(),
                        now,
                        affectedMonths,
                        restoredAccountsById,
                        restoredCategoriesById);

        // Step 8: Re-insert budgets
        int budgetsRestored =
                restoreCleanBudgets(userId, archive.budgets(), now, restoredCategoriesById);

        // Step 9: Purge any stale monthly reporting snapshots and rebuild restored transaction months
        applicationEvents.publishEvent(
                new BackupRestoreReportRebuildEvent(userId, true, Set.copyOf(affectedMonths)));

        return new RestoreCommitResult(
                accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
    }

    private void purgeUserLedgerData(UUID userId) {
        if (entityManager != null) {
            entityManager.flush();
        }
        try {
            budgetRepo.deleteByUserId(userId);
            transactionRepo.deleteByUserId(userId);
            categoryRepo.deleteByUserId(userId);
            accountRepo.deleteByUserId(userId);
            if (entityManager != null) {
                entityManager.clear();
            }
        } catch (DataIntegrityViolationException ex) {
            throw translatePurgeConstraintConflict(ex);
        }
    }

    private int restoreCleanAccounts(
            UUID userId,
            List<AccountSnapshot> accounts,
            OffsetDateTime now,
            Map<UUID, AccountEntity> restoredAccountsById) {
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
            AccountEntity saved = persistNewEntity(accountRepo, a);
            restoredAccountsById.put(saved.getId(), saved);
            accountsRestored++;
        }
        return accountsRestored;
    }

    private int restoreCleanCategories(
            UUID userId,
            List<CategorySnapshot> categories,
            OffsetDateTime now,
            Map<UUID, CategoryEntity> restoredCategoriesById) {
        int categoriesRestored = 0;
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
            CategoryEntity saved = persistNewEntity(categoryRepo, c);
            restoredCategoriesById.put(catId, saved);
            categoriesRestored++;
        }

        for (CategorySnapshot s : categories) {
            if (s.parentId() != null && restoredCategoriesById.containsKey(s.parentId())) {
                CategoryEntity child = restoredCategoriesById.get(s.id());
                if (child != null) {
                    child.setParent(restoredCategoriesById.get(s.parentId()));
                    if (entityManager == null) {
                        categoryRepo.save(child);
                    }
                }
            }
        }
        return categoriesRestored;
    }

    private int restoreCleanTransactions(
            UUID userId,
            List<TransactionSnapshot> transactions,
            OffsetDateTime now,
            Set<YearMonth> affectedMonths,
            Map<UUID, AccountEntity> restoredAccountsById,
            Map<UUID, CategoryEntity> restoredCategoriesById) {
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
                resolveAccountEntity(s.accountId(), restoredAccountsById).ifPresent(t::setAccount);
            }
            if (s.toAccountId() != null) {
                resolveAccountEntity(s.toAccountId(), restoredAccountsById).ifPresent(t::setToAccount);
            }
            if (s.categoryId() != null) {
                resolveCategoryEntity(s.categoryId(), restoredCategoriesById).ifPresent(t::setCategory);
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
            TransactionEntity saved = persistNewEntity(transactionRepo, t);
            if (s.source() != null) {
                transactionSources.upsert(saved.getId(), s.source());
            }
            if (s.txnDate() != null) {
                affectedMonths.add(YearMonth.from(s.txnDate()));
            }
            transactionsRestored++;
        }
        return transactionsRestored;
    }

    private int restoreCleanBudgets(
            UUID userId,
            List<BudgetSnapshot> budgets,
            OffsetDateTime now,
            Map<UUID, CategoryEntity> restoredCategoriesById) {
        int budgetsRestored = 0;
        for (BudgetSnapshot s : budgets) {
            BudgetEntity b = new BudgetEntity();
            b.setId(s.id() != null ? s.id() : UuidGenerator.nextUuid());
            b.setUserId(userId);
            if (s.categoryId() != null) {
                resolveCategoryEntity(s.categoryId(), restoredCategoriesById).ifPresent(b::setCategory);
            }
            b.setAmount(s.amount());
            b.setPeriod(s.period() != null ? s.period() : "monthly");
            b.setStartDate(s.startDate());
            b.setEndDate(s.endDate());
            b.setCreatedAt(s.createdAt() != null ? s.createdAt() : now);
            b.setUpdatedAt(s.updatedAt() != null ? s.updatedAt() : now);
            persistNewEntity(budgetRepo, b);
            budgetsRestored++;
        }
        return budgetsRestored;
    }

    /**
     * Executes a MERGE restore by locking user accounts, preserving existing records, remapping
     * IDs, validating post-mapping transfer endpoints, and inserting new items.
     */
    @Transactional
    public RestoreCommitResult executeMergeRestore(UUID userId, ParsedBackupArchive archive) {
        OffsetDateTime now = OffsetDateTime.now();

        // Step 1: Identify accounts whose immutable source documents depend on the archived UUID.
        Set<UUID> sourceBackedAccountIds =
                sourceBackedAccountIds(archive.accounts(), archive.transactions());

        // Step 2: Lock existing user accounts before resolution and keep row locks until commit so
        // concurrent deletions cannot remove a reused account mid-restore.
        if (entityManager != null) {
            entityManager
                    .createNativeQuery("SELECT id FROM accounts WHERE user_id = :userId ORDER BY id FOR UPDATE")
                    .setParameter("userId", userId)
                    .getResultList();
        }

        // Step 3: Map and create missing accounts. Source-backed accounts keep their UUID because the
        // deterministic Mongo document identity includes it; silently merging them would break reset
        // and deduplication.
        Map<String, AccountEntity> existingAccountsByName = new HashMap<>();
        for (AccountEntity a : accountRepo.findByUserId(userId)) {
            existingAccountsByName.put(a.getName().trim().toLowerCase(), a);
        }

        Map<UUID, UUID> accountIdMap = new HashMap<>();
        Map<UUID, AccountEntity> targetAccountsById = new HashMap<>();
        int accountsRestored = 0;
        for (AccountSnapshot s : archive.accounts()) {
            String key = s.name().trim().toLowerCase();
            if (existingAccountsByName.containsKey(key)) {
                AccountEntity existingAccount = existingAccountsByName.get(key);
                UUID existingId = existingAccount.getId();
                if (sourceBackedAccountIds.contains(s.id()) && !s.id().equals(existingId)) {
                    throw new RestoreTargetConflictException(
                            RestoreTargetConflictException.CODE_SOURCE_ACCOUNT_REMAP_UNSAFE,
                            "SOURCE_ACCOUNT_REMAP_UNSAFE: source-backed account "
                                    + s.id()
                                    + " cannot be merged into "
                                    + existingId
                                    + "; restore it with its original identity",
                            Map.of(
                                    "sourceAccountId", s.id().toString(),
                                    "existingAccountId", existingId.toString()));
                }
                accountIdMap.put(s.id(), existingId);
                targetAccountsById.put(existingId, existingAccount);
            } else {
                boolean preserveId = sourceBackedAccountIds.contains(s.id());
                UUID newId = preserveId ? s.id() : UuidGenerator.nextUuid();
                if (preserveId) {
                    checkCrossUserIdConflicts("accounts", "account", List.of(newId), userId);
                }
                AccountEntity a = new AccountEntity();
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
                AccountEntity saved = persistNewEntity(accountRepo, a);
                existingAccountsByName.put(key, saved);
                accountIdMap.put(s.id(), newId);
                targetAccountsById.put(newId, saved);
                accountsRestored++;
            }
        }

        // Step 4: Reject transfer collisions where two archive accounts resolved to the same target
        validateMergedTransferEndpoints(archive.transactions(), accountIdMap);

        // Step 5: Map and create missing categories (Pass 1: Save base categories)
        Map<String, CategoryEntity> existingCategoriesByNameAndType = new HashMap<>();
        for (CategoryEntity c : categoryRepo.findByUserIdOrderBySortOrderAscNameAsc(userId)) {
            existingCategoriesByNameAndType.put(c.getName().trim().toLowerCase() + ":" + c.getType(), c);
        }

        Map<UUID, UUID> categoryIdMap = new HashMap<>();
        Map<UUID, CategoryEntity> targetCategoriesById = new HashMap<>();
        int categoriesRestored = 0;
        for (CategorySnapshot s : archive.categories()) {
            String key = s.name().trim().toLowerCase() + ":" + s.type();
            if (existingCategoriesByNameAndType.containsKey(key)) {
                CategoryEntity existingCategory = existingCategoriesByNameAndType.get(key);
                categoryIdMap.put(s.id(), existingCategory.getId());
                targetCategoriesById.put(existingCategory.getId(), existingCategory);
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
                CategoryEntity saved = persistNewEntity(categoryRepo, c);
                existingCategoriesByNameAndType.put(key, saved);
                categoryIdMap.put(s.id(), newId);
                targetCategoriesById.put(newId, saved);
                categoriesRestored++;
            }
        }

        // Step 5b: Link parent relationships for merged/created categories in Pass 2
        for (CategorySnapshot s : archive.categories()) {
            if (s.parentId() != null && categoryIdMap.containsKey(s.parentId())) {
                UUID effectiveId = categoryIdMap.get(s.id());
                UUID effectiveParentId = categoryIdMap.get(s.parentId());
                if (effectiveId != null
                        && effectiveParentId != null
                        && !effectiveId.equals(effectiveParentId)) {
                    resolveCategoryEntity(effectiveId, targetCategoriesById)
                            .ifPresent(
                                    child -> {
                                        if (child.getParent() == null) {
                                            resolveCategoryEntity(effectiveParentId, targetCategoriesById)
                                                    .ifPresent(
                                                            parent -> {
                                                                child.setParent(parent);
                                                                if (entityManager == null) {
                                                                    categoryRepo.save(child);
                                                                }
                                                            });
                                        }
                                    });
                }
            }
        }

        // Step 6: Insert non-duplicate transactions and collect affected calendar months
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
                resolveAccountEntity(mappedAccountId, targetAccountsById).ifPresent(t::setAccount);
            }
            if (mappedToAccountId != null) {
                resolveAccountEntity(mappedToAccountId, targetAccountsById).ifPresent(t::setToAccount);
            }
            if (mappedCategoryId != null) {
                resolveCategoryEntity(mappedCategoryId, targetCategoriesById).ifPresent(t::setCategory);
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
            TransactionEntity saved = persistNewEntity(transactionRepo, t);
            if (s.source() != null
                    && (s.source().sourceDocumentRef() == null
                            || transactionSources
                                    .findTransactionIdBySourceDocumentRef(s.source().sourceDocumentRef())
                                    .isEmpty())) {
                transactionSources.upsert(saved.getId(), s.source());
            }
            if (s.txnDate() != null) {
                insertedMonths.add(YearMonth.from(s.txnDate()));
            }
            transactionsRestored++;
        }

        // Step 7: Upsert budgets
        int budgetsRestored = 0;
        for (BudgetSnapshot s : archive.budgets()) {
            UUID mappedCategoryId = s.categoryId() != null ? categoryIdMap.get(s.categoryId()) : null;
            if (mappedCategoryId == null) {
                continue;
            }

            Optional<BudgetEntity> existingBudget =
                    budgetRepo.findByUserIdAndCategoryIdAndStartDate(userId, mappedCategoryId, s.startDate());

            BudgetEntity b = existingBudget.orElseGet(BudgetEntity::new);
            boolean isNewBudget = b.getId() == null;
            if (isNewBudget) {
                b.setId(UuidGenerator.nextUuid());
                b.setCreatedAt(now);
            }
            b.setUserId(userId);
            resolveCategoryEntity(mappedCategoryId, targetCategoriesById).ifPresent(b::setCategory);
            b.setAmount(s.amount());
            b.setPeriod(s.period() != null ? s.period() : "monthly");
            b.setStartDate(s.startDate());
            b.setEndDate(s.endDate());
            b.setUpdatedAt(now);
            if (isNewBudget) {
                persistNewEntity(budgetRepo, b);
            } else {
                budgetRepo.save(b);
            }
            budgetsRestored++;
        }

        // Step 8: Rebuild monthly reporting snapshots for calendar months where transactions were added
        if (!insertedMonths.isEmpty()) {
            applicationEvents.publishEvent(
                    new BackupRestoreReportRebuildEvent(userId, false, Set.copyOf(insertedMonths)));
        }

        return new RestoreCommitResult(
                accountsRestored, categoriesRestored, transactionsRestored, budgetsRestored);
    }

    private <T> T persistNewEntity(JpaRepository<T, UUID> repository, T entity) {
        if (entityManager != null) {
            entityManager.persist(entity);
            return entity;
        }
        return repository.save(entity);
    }

    private Optional<AccountEntity> resolveAccountEntity(
            UUID accountId, Map<UUID, AccountEntity> localAccountsById) {
        AccountEntity local = localAccountsById.get(accountId);
        if (local != null) {
            return Optional.of(local);
        }
        return accountRepo.findById(accountId);
    }

    private Optional<CategoryEntity> resolveCategoryEntity(
            UUID categoryId, Map<UUID, CategoryEntity> localCategoriesById) {
        CategoryEntity local = localCategoriesById.get(categoryId);
        if (local != null) {
            return Optional.of(local);
        }
        return categoryRepo.findById(categoryId);
    }

    private void checkCleanPreservedIdConflicts(UUID userId, ParsedBackupArchive archive) {
        if (entityManager == null) {
            return;
        }
        checkCrossUserIdConflicts(
                "accounts",
                "account",
                archive.accounts().stream().map(AccountSnapshot::id).filter(Objects::nonNull).toList(),
                userId);
        checkCrossUserIdConflicts(
                "categories",
                "category",
                archive.categories().stream().map(CategorySnapshot::id).filter(Objects::nonNull).toList(),
                userId);
        checkCrossUserIdConflicts(
                "transactions",
                "transaction",
                archive.transactions().stream()
                        .map(TransactionSnapshot::id)
                        .filter(Objects::nonNull)
                        .toList(),
                userId);
        checkCrossUserIdConflicts(
                "budgets",
                "budget",
                archive.budgets().stream().map(BudgetSnapshot::id).filter(Objects::nonNull).toList(),
                userId);
    }

    private void checkCrossUserIdConflicts(
            String tableName, String entityType, List<UUID> candidateIds, UUID userId) {
        if (entityManager == null || candidateIds == null || candidateIds.isEmpty()) {
            return;
        }
        for (int start = 0; start < candidateIds.size(); start += ID_CONFLICT_BATCH_SIZE) {
            int end = Math.min(start + ID_CONFLICT_BATCH_SIZE, candidateIds.size());
            List<UUID> batch = candidateIds.subList(start, end);
            String sql =
                    "SELECT id FROM "
                            + tableName
                            + " WHERE user_id <> :userId AND id IN (:ids) ORDER BY id LIMIT 1";
            List<?> rows =
                    entityManager
                            .createNativeQuery(sql)
                            .setParameter("userId", userId)
                            .setParameter("ids", batch)
                            .getResultList();
            if (!rows.isEmpty()) {
                String conflictingId = String.valueOf(rows.getFirst());
                throw new RestoreTargetConflictException(
                        RestoreTargetConflictException.CODE_ID_CONFLICT,
                        "Cannot restore "
                                + entityType
                                + " "
                                + conflictingId
                                + " because that identifier belongs to another user",
                        Map.of("entityType", entityType, "conflictingId", conflictingId));
            }
        }
    }

    private void checkCleanBlockingDependencies(UUID userId) {
        if (entityManager == null) {
            return;
        }
        List<String> blockingDependencies = new ArrayList<>();
        Boolean hasReceiptPostings =
                (Boolean)
                        entityManager
                                .createNativeQuery(
                                        """
                                        SELECT EXISTS (
                                            SELECT 1
                                            FROM receipt_postings rp
                                            JOIN transactions t ON t.id = rp.transaction_id
                                            WHERE t.user_id = :userId
                                        )
                                        """)
                                .setParameter("userId", userId)
                                .getSingleResult();
        if (Boolean.TRUE.equals(hasReceiptPostings)) {
            blockingDependencies.add("RECEIPT_POSTINGS");
        }

        Boolean hasCsvCategoryRefs =
                (Boolean)
                        entityManager
                                .createNativeQuery(
                                        """
                                        SELECT EXISTS (
                                            SELECT 1
                                            FROM csv_import_sessions s
                                            JOIN categories c ON c.id = s.target_category_id
                                            WHERE c.user_id = :userId
                                        )
                                        """)
                                .setParameter("userId", userId)
                                .getSingleResult();
        if (Boolean.TRUE.equals(hasCsvCategoryRefs)) {
            blockingDependencies.add("CSV_IMPORT_SESSIONS");
        }

        if (!blockingDependencies.isEmpty()) {
            throw new RestoreTargetConflictException(
                    RestoreTargetConflictException.CODE_DEPENDENCIES_BLOCK_CLEAN,
                    "Clean restore is blocked by existing receipt postings or CSV import sessions; use MERGE instead.",
                    Map.of("dependencies", blockingDependencies, "suggestedStrategy", "MERGE"));
        }
    }

    private void deferLinkedMailCandidates(UUID userId, OffsetDateTime now) {
        if (entityManager == null) {
            return;
        }
        entityManager
                .createNativeQuery(
                        """
                        UPDATE mail_import_candidates c
                        SET last_confirmed_transaction_id = c.active_transaction_id,
                            active_transaction_id = NULL,
                            status = 'DEFERRED',
                            defer_reason = 'SOURCE_TRANSACTION_DELETED',
                            confirmation_generation = c.confirmation_generation + 1,
                            version = c.version + 1,
                            updated_at = :now
                        WHERE c.user_id = :userId
                          AND c.status = 'CONFIRMED'
                          AND c.active_transaction_id IN (
                              SELECT t.id FROM transactions t WHERE t.user_id = :userId
                          )
                        """)
                .setParameter("userId", userId)
                .setParameter("now", now)
                .executeUpdate();
    }

    private RuntimeException translatePurgeConstraintConflict(DataIntegrityViolationException ex) {
        Throwable root = ex.getMostSpecificCause();
        String msg = root != null && root.getMessage() != null ? root.getMessage() : "";
        List<String> dependencies = new ArrayList<>();
        if (msg.contains("receipt_postings")) {
            dependencies.add("RECEIPT_POSTINGS");
        }
        if (msg.contains("csv_import_sessions")) {
            dependencies.add("CSV_IMPORT_SESSIONS");
        }
        if (dependencies.isEmpty()) {
            return ex;
        }
        return new RestoreTargetConflictException(
                RestoreTargetConflictException.CODE_DEPENDENCIES_BLOCK_CLEAN,
                "Clean restore is blocked by existing receipt postings or CSV import sessions; use MERGE instead.",
                Map.of("dependencies", dependencies, "suggestedStrategy", "MERGE"));
    }

    private void validateMergedTransferEndpoints(
            List<TransactionSnapshot> transactions, Map<UUID, UUID> accountIdMap) {
        for (TransactionSnapshot s : transactions) {
            if (!TYPE_TRANSFER.equalsIgnoreCase(s.type())) {
                continue;
            }
            UUID mappedAccountId = s.accountId() != null ? accountIdMap.get(s.accountId()) : null;
            UUID mappedToAccountId = s.toAccountId() != null ? accountIdMap.get(s.toAccountId()) : null;
            if (mappedAccountId != null && mappedAccountId.equals(mappedToAccountId)) {
                Map<String, Object> details = new HashMap<>();
                if (s.id() != null) {
                    details.put("transactionId", s.id().toString());
                }
                details.put("resolvedAccountId", mappedAccountId.toString());
                throw new RestoreTargetConflictException(
                        RestoreTargetConflictException.CODE_TRANSFER_ACCOUNT_CONFLICT,
                        "Cannot merge transfer because both accounts resolved to target account "
                                + mappedAccountId,
                        details);
            }
        }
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
