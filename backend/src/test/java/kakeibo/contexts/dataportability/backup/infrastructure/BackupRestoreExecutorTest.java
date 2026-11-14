package kakeibo.contexts.dataportability.backup.infrastructure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.BackupRestoreReportRebuildEvent;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreTargetConflictException;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.BudgetSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.CategorySnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

class BackupRestoreExecutorTest {

    private AccountJpaRepository accountRepo;
    private CategoryJpaRepository categoryRepo;
    private TransactionJpaRepository transactionRepo;
    private BudgetJpaRepository budgetRepo;
    private TransactionSourceRepository transactionSources;
    private ApplicationEventPublisher applicationEvents;
    private BackupRestoreExecutor executor;

    @BeforeEach
    void setUp() {
        accountRepo = mock(AccountJpaRepository.class);
        categoryRepo = mock(CategoryJpaRepository.class);
        transactionRepo = mock(TransactionJpaRepository.class);
        budgetRepo = mock(BudgetJpaRepository.class);
        transactionSources = mock(TransactionSourceRepository.class);
        applicationEvents = mock(ApplicationEventPublisher.class);
        when(accountRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(categoryRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(transactionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(budgetRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        executor =
                new BackupRestoreExecutor(
                        accountRepo,
                        categoryRepo,
                        transactionRepo,
                        budgetRepo,
                        transactionSources,
                        applicationEvents);
    }

    @Test
    @DisplayName("Should purge old data and re-insert archive records during CLEAN_RESTORE")
    void shouldExecuteCleanRestore() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID parentCategoryId = UUID.randomUUID();
        UUID childCategoryId = UUID.randomUUID();

        AccountSnapshot account =
                new AccountSnapshot(
                        accountId,
                        "Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.valueOf(5000),
                        null,
                        null);
        CategorySnapshot parentCategory =
                new CategorySnapshot(
                        parentCategoryId, "Food", "expense", null, 0, "utensils", "#FF0000", null, null);
        CategorySnapshot childCategory =
                new CategorySnapshot(
                        childCategoryId,
                        "Groceries",
                        "expense",
                        parentCategoryId,
                        1,
                        "cart",
                        "#FF5555",
                        null,
                        null);
        TransactionSnapshot transaction =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        childCategoryId,
                        "Store",
                        "Lunch",
                        "posted",
                        null,
                        null);
        BudgetSnapshot budget =
                new BudgetSnapshot(
                        UUID.randomUUID(),
                        childCategoryId,
                        "Groceries",
                        BigDecimal.valueOf(30000),
                        "monthly",
                        LocalDate.of(2026, 8, 1),
                        LocalDate.of(2026, 8, 31),
                        null,
                        null);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 2, 1, 1, "sha"),
                        List.of(account),
                        List.of(parentCategory, childCategory),
                        List.of(transaction),
                        List.of(budget));

        RestoreCommitResult result = executor.executeCleanRestore(userId, archive);

        assertThat(result.accountsRestored()).isEqualTo(1);
        assertThat(result.categoriesRestored()).isEqualTo(2);
        assertThat(result.transactionsRestored()).isEqualTo(1);
        assertThat(result.budgetsRestored()).isEqualTo(1);

        verify(budgetRepo).deleteByUserId(userId);
        verify(transactionRepo).deleteByUserId(userId);
        verify(categoryRepo).deleteByUserId(userId);
        verify(accountRepo).deleteByUserId(userId);

        verify(accountRepo, atLeastOnce()).save(any(AccountEntity.class));
        verify(categoryRepo, atLeastOnce()).save(any(CategoryEntity.class));
        ArgumentCaptor<TransactionEntity> txnCaptor =
                ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepo).save(txnCaptor.capture());
        assertThat(txnCaptor.getValue().getUpdatedAt()).isNotNull();
        assertThat(txnCaptor.getValue().getOriginKind()).isEqualTo("regular");
        verify(budgetRepo, atLeastOnce()).save(any(BudgetEntity.class));
    }

    @Test
    @DisplayName("Should restore account provider metadata during CLEAN_RESTORE")
    void shouldRestoreAccountProviderDuringCleanRestore() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        AccountSnapshot account =
                new AccountSnapshot(
                        accountId,
                        "MUFG",
                        "bank",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null,
                        AccountProvider.MUFG);
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 0, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(),
                        List.of());

        executor.executeCleanRestore(userId, archive);

        ArgumentCaptor<AccountEntity> accountCaptor =
                ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepo).save(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getProvider()).isEqualTo(AccountProvider.MUFG);
    }

    @Test
    @DisplayName("Should preserve imported transaction provenance during CLEAN_RESTORE")
    void shouldPreserveImportedTransactionProvenanceDuringCleanRestore() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        TransactionSource source = new TransactionSource((short) 101, accountId, "doc-1", (short) 1);
        TransactionSnapshot transaction =
                new TransactionSnapshot(
                        transactionId,
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        null,
                        "Store",
                        "Lunch",
                        "posted",
                        null,
                        null,
                        "mufg:doc-1",
                        source);
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(
                                new AccountSnapshot(
                                        accountId,
                                        "MUFG",
                                        "bank",
                                        "JPY",
                                        null,
                                        null,
                                        BigDecimal.ZERO,
                                        null,
                                        BigDecimal.ZERO,
                                        null,
                                        null,
                                        AccountProvider.MUFG)),
                        List.of(),
                        List.of(transaction),
                        List.of());

        executor.executeCleanRestore(userId, archive);

        ArgumentCaptor<TransactionEntity> transactionCaptor =
                ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepo).save(transactionCaptor.capture());
        assertThat(transactionCaptor.getValue().getIdempotencyKey()).isEqualTo("mufg:doc-1");
        verify(transactionSources).upsert(transactionId, source);
    }

    @Test
    @DisplayName("Should reject MERGE when a source-backed account would change identity")
    void shouldRejectUnsafeSourceBackedAccountRemapDuringMerge() {
        UUID userId = UUID.randomUUID();
        UUID existingAccountId = UUID.randomUUID();
        UUID backupAccountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        AccountEntity existingAccount = new AccountEntity();
        existingAccount.setId(existingAccountId);
        existingAccount.setName("MUFG");
        existingAccount.setUserId(userId);

        AccountSnapshot backupAccount =
                new AccountSnapshot(
                        backupAccountId,
                        "MUFG",
                        "bank",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null,
                        AccountProvider.MUFG);

        TransactionSource backupSource =
                new TransactionSource((short) 101, backupAccountId, "doc-1", (short) 1);
        TransactionSnapshot backupTxn =
                new TransactionSnapshot(
                        transactionId,
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        backupAccountId,
                        null,
                        null,
                        "Store",
                        "Lunch",
                        "posted",
                        null,
                        null,
                        "mufg:doc-1",
                        backupSource);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(backupAccount),
                        List.of(),
                        List.of(backupTxn),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of(existingAccount));
        assertThatThrownBy(() -> executor.executeMergeRestore(userId, archive))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOURCE_ACCOUNT_REMAP_UNSAFE")
                .hasMessageContaining(backupAccountId.toString());

        verify(transactionRepo, never()).save(any());
        verify(transactionSources, never()).upsert(any(), any());
    }

    @Test
    @DisplayName("Should preserve the archived ID when creating a source-backed account during MERGE")
    void shouldPreserveSourceBackedAccountIdentityDuringMerge() {
        UUID userId = UUID.randomUUID();
        UUID backupAccountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();

        AccountSnapshot backupAccount =
                new AccountSnapshot(
                        backupAccountId,
                        "MUFG",
                        "bank",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null,
                        AccountProvider.MUFG);
        TransactionSource backupSource =
                new TransactionSource((short) 101, backupAccountId, "doc-1", (short) 1);
        TransactionSnapshot backupTxn =
                new TransactionSnapshot(
                        transactionId,
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        backupAccountId,
                        null,
                        null,
                        "Store",
                        "Lunch",
                        "posted",
                        null,
                        null,
                        "mufg:doc-1",
                        backupSource);
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(backupAccount),
                        List.of(),
                        List.of(backupTxn),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of());
        when(accountRepo.findById(backupAccountId))
                .thenAnswer(
                        ignored -> {
                            AccountEntity restored = new AccountEntity();
                            restored.setId(backupAccountId);
                            restored.setName("MUFG");
                            restored.setUserId(userId);
                            return Optional.of(restored);
                        });
        when(transactionRepo.existsDuplicate(any(), any(), any(), any(), any())).thenReturn(false);

        RestoreCommitResult result = executor.executeMergeRestore(userId, archive);

        assertThat(result.accountsRestored()).isEqualTo(1);
        ArgumentCaptor<AccountEntity> accountCaptor =
                ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepo).save(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getId()).isEqualTo(backupAccountId);
        verify(transactionSources)
                .upsert(any(UUID.class), ArgumentMatchers.eq(backupSource));
    }

    @Test
    @DisplayName("Should preserve the original provider account after a flexible transaction move")
    void shouldPreserveOriginalProviderAccountAfterFlexibleMove() {
        UUID userId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID currentAccountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        AccountSnapshot sourceAccount =
                new AccountSnapshot(
                        sourceAccountId,
                        "MUFG",
                        "bank",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null,
                        AccountProvider.MUFG);
        AccountSnapshot currentAccount =
                new AccountSnapshot(
                        currentAccountId,
                        "Cash",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null);
        TransactionSource source =
                new TransactionSource((short) 101, sourceAccountId, "doc-moved", (short) 2);
        TransactionSnapshot transaction =
                new TransactionSnapshot(
                        transactionId,
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        currentAccountId,
                        null,
                        null,
                        "Store",
                        "Moved import",
                        "posted",
                        null,
                        null,
                        "mufg:doc-moved",
                        source);
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 2, 0, 1, 0, "sha"),
                        List.of(sourceAccount, currentAccount),
                        List.of(),
                        List.of(transaction),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of());
        when(accountRepo.findById(any())).thenAnswer(ignored -> Optional.empty());
        when(transactionRepo.existsDuplicate(any(), any(), any(), any(), any())).thenReturn(false);

        RestoreCommitResult result = executor.executeMergeRestore(userId, archive);

        assertThat(result.accountsRestored()).isEqualTo(2);
        ArgumentCaptor<AccountEntity> accountCaptor =
                ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepo, Mockito.times(2)).save(accountCaptor.capture());
        assertThat(accountCaptor.getAllValues())
                .anySatisfy(account -> assertThat(account.getId()).isEqualTo(sourceAccountId));
        verify(transactionSources).upsert(any(UUID.class), ArgumentMatchers.eq(source));
    }

    @Test
    @DisplayName("Should reject provenance whose provider account is absent from the archive")
    void shouldRejectMissingProviderAccountDuringMerge() {
        UUID userId = UUID.randomUUID();
        UUID currentAccountId = UUID.randomUUID();
        UUID missingSourceAccountId = UUID.randomUUID();
        AccountSnapshot currentAccount =
                new AccountSnapshot(
                        currentAccountId,
                        "Cash",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null);
        TransactionSource source =
                new TransactionSource((short) 101, missingSourceAccountId, "doc-missing", (short) 2);
        TransactionSnapshot transaction =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.ONE,
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        currentAccountId,
                        null,
                        null,
                        "Store",
                        "Missing source account",
                        "posted",
                        null,
                        null,
                        "mufg:doc-missing",
                        source);
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(currentAccount),
                        List.of(),
                        List.of(transaction),
                        List.of());

        assertThatThrownBy(() -> executor.executeMergeRestore(userId, archive))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOURCE_ACCOUNT_MISSING")
                .hasMessageContaining(missingSourceAccountId.toString());
    }

    @Test
    @DisplayName("Should deduplicate existing accounts and categories during MERGE")
    void shouldExecuteMergeRestore() {
        UUID userId = UUID.randomUUID();
        UUID existingAccountId = UUID.randomUUID();
        UUID backupAccountId = UUID.randomUUID();

        AccountEntity existingAccount = new AccountEntity();
        existingAccount.setId(existingAccountId);
        existingAccount.setName("Wallet");
        existingAccount.setUserId(userId);

        AccountSnapshot backupAccount =
                new AccountSnapshot(
                        backupAccountId,
                        "Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.valueOf(5000),
                        null,
                        null);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 0, 0, "sha"),
                        List.of(backupAccount),
                        List.of(),
                        List.of(),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of(existingAccount));

        RestoreCommitResult result = executor.executeMergeRestore(userId, archive);

        assertThat(result.accountsRestored()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should insert non-duplicate transactions with non-null updatedAt during MERGE")
    void shouldExecuteMergeRestoreForTransactions() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        AccountEntity account = new AccountEntity();
        account.setId(accountId);
        account.setName("Wallet");
        account.setUserId(userId);

        AccountSnapshot backupAccount =
                new AccountSnapshot(
                        accountId,
                        "Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.valueOf(5000),
                        null,
                        null);

        TransactionSnapshot backupTxn =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        null,
                        "Store",
                        "Lunch",
                        "posted",
                        null,
                        null);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(backupAccount),
                        List.of(),
                        List.of(backupTxn),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of(account));
        when(accountRepo.findById(accountId)).thenReturn(Optional.of(account));
        when(transactionRepo.existsDuplicate(any(), any(), any(), any(), any())).thenReturn(false);

        RestoreCommitResult result = executor.executeMergeRestore(userId, archive);

        assertThat(result.transactionsRestored()).isEqualTo(1);
        ArgumentCaptor<TransactionEntity> txnCaptor =
                ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepo).save(txnCaptor.capture());
        assertThat(txnCaptor.getValue().getUpdatedAt()).isNotNull();
        assertThat(txnCaptor.getValue().getOriginKind()).isEqualTo("regular");
    }

    @Test
    @DisplayName("Should preserve snapshot updatedAt or fallback to createdAt on clean restore")
    void shouldPreserveTransactionTimestampsOnCleanRestore() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        OffsetDateTime customCreated = OffsetDateTime.parse("2026-08-01T10:00:00Z");
        OffsetDateTime customUpdated = OffsetDateTime.parse("2026-08-02T12:00:00Z");

        AccountSnapshot account =
                new AccountSnapshot(
                        accountId,
                        "Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.valueOf(5000),
                        customCreated,
                        customUpdated);

        TransactionSnapshot txnWithUpdated =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        null,
                        "Store",
                        "Lunch",
                        "posted",
                        customCreated,
                        customUpdated);

        TransactionSnapshot legacyTxnWithoutUpdated =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(500),
                        "JPY",
                        LocalDate.of(2026, 8, 2),
                        accountId,
                        null,
                        null,
                        "Cafe",
                        "Coffee",
                        "posted",
                        customCreated,
                        null);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 2, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(txnWithUpdated, legacyTxnWithoutUpdated),
                        List.of());

        RestoreCommitResult result = executor.executeCleanRestore(userId, archive);

        assertThat(result.transactionsRestored()).isEqualTo(2);
        ArgumentCaptor<TransactionEntity> txnCaptor =
                ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepo, Mockito.times(2)).save(txnCaptor.capture());
        List<TransactionEntity> savedTxns = txnCaptor.getAllValues();
        assertThat(savedTxns.get(0).getCreatedAt()).isEqualTo(customCreated);
        assertThat(savedTxns.get(0).getUpdatedAt()).isEqualTo(customUpdated);
        assertThat(savedTxns.get(1).getCreatedAt()).isEqualTo(customCreated);
        assertThat(savedTxns.get(1).getUpdatedAt()).isEqualTo(customCreated);
    }

    @Test
    void shouldPreserveAccountIdentityForLegacyMongoProvenanceWithoutProviderAccountRef() {
        UUID userId = UUID.randomUUID();
        UUID backupAccountId = UUID.randomUUID();
        AccountSnapshot account =
                new AccountSnapshot(
                        backupAccountId,
                        "MUFG",
                        "bank",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null,
                        AccountProvider.MUFG);
        TransactionSnapshot transaction =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.ONE,
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        backupAccountId,
                        null,
                        null,
                        "Store",
                        null,
                        "posted",
                        null,
                        null,
                        "mufg:legacy-doc",
                        new TransactionSource((short) 101, "legacy-doc", (short) 1));
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(transaction),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of());
        when(accountRepo.findById(backupAccountId))
                .thenAnswer(
                        ignored -> {
                            AccountEntity restored = new AccountEntity();
                            restored.setId(backupAccountId);
                            restored.setUserId(userId);
                            return Optional.of(restored);
                        });

        executor.executeMergeRestore(userId, archive);

        ArgumentCaptor<AccountEntity> accountCaptor =
                ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepo).save(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getId()).isEqualTo(backupAccountId);
    }

    @Test
    void shouldRejectArchiveWhenMongoProvenanceDisagreesWithTransactionAccount() {
        UUID userId = UUID.randomUUID();
        UUID backupAccountId = UUID.randomUUID();
        AccountSnapshot account =
                new AccountSnapshot(
                        backupAccountId,
                        "Cash",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null);
        TransactionSnapshot transaction =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.ONE,
                        "JPY",
                        LocalDate.of(2026, 8, 1),
                        backupAccountId,
                        null,
                        null,
                        "Store",
                        null,
                        "posted",
                        null,
                        null,
                        "mufg:doc",
                        new TransactionSource(
                                "bank_csv",
                                "mufg",
                                "invalid-uuid-reference",
                                "doc",
                                null,
                                null,
                                null,
                                null,
                                "doc",
                                null,
                                OffsetDateTime.now(),
                                OffsetDateTime.now(),
                                (short) 101,
                                "doc",
                                (short) 1));
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(transaction),
                        List.of());

        assertThatThrownBy(() -> executor.executeMergeRestore(userId, archive))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOURCE_ACCOUNT_ID_MISMATCH");
    }

    @Test
    @DisplayName(
            "Should restore account archive state and transaction origin metadata during clean restore")
    void shouldRestoreAccountArchiveAndTransactionOriginDuringCleanRestore() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID txnId = UUID.randomUUID();
        UUID originAccountId = UUID.randomUUID();
        UUID originOpId = UUID.randomUUID();
        OffsetDateTime archivedAt = OffsetDateTime.parse("2026-08-05T10:00:00Z");
        OffsetDateTime convertedAt = OffsetDateTime.parse("2026-08-05T10:05:00Z");

        AccountSnapshot account =
                new AccountSnapshot(
                        accountId,
                        "Archived Bank",
                        "bank",
                        "JPY",
                        "bank",
                        "#123456",
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.valueOf(100000),
                        null,
                        null,
                        AccountProvider.MUFG,
                        archivedAt);

        TransactionSnapshot txn =
                new TransactionSnapshot(
                        txnId,
                        "income",
                        BigDecimal.valueOf(25000),
                        "JPY",
                        LocalDate.of(2026, 8, 5),
                        accountId,
                        null,
                        null,
                        null,
                        "Transfer preservation note",
                        "posted",
                        null,
                        null,
                        null,
                        null,
                        "account_deletion_transfer",
                        originAccountId,
                        "Deleted Cash Wallet",
                        "INCOMING",
                        originOpId,
                        convertedAt);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(txn),
                        List.of());

        executor.executeCleanRestore(userId, archive);

        ArgumentCaptor<AccountEntity> accountCaptor =
                ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepo, atLeastOnce()).save(accountCaptor.capture());
        AccountEntity savedAccount = accountCaptor.getValue();
        assertThat(savedAccount.getArchivedAt()).isEqualTo(archivedAt);

        ArgumentCaptor<TransactionEntity> txnCaptor =
                ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepo, atLeastOnce()).save(txnCaptor.capture());
        TransactionEntity savedTxn = txnCaptor.getValue();
        assertThat(savedTxn.getOriginKind()).isEqualTo("account_deletion_transfer");
        assertThat(savedTxn.getOriginAccountId()).isEqualTo(originAccountId);
        assertThat(savedTxn.getOriginAccountName()).isEqualTo("Deleted Cash Wallet");
        assertThat(savedTxn.getOriginTransferDirection()).isEqualTo("INCOMING");
        assertThat(savedTxn.getOriginOperationId()).isEqualTo(originOpId);
        assertThat(savedTxn.getOriginConvertedAt()).isEqualTo(convertedAt);
    }

    @Test
    @DisplayName(
            "Should restore account archive state and transaction origin metadata during merge restore")
    void shouldRestoreAccountArchiveAndTransactionOriginDuringMergeRestore() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID txnId = UUID.randomUUID();
        UUID originAccountId = UUID.randomUUID();
        UUID originOpId = UUID.randomUUID();
        OffsetDateTime archivedAt = OffsetDateTime.parse("2026-08-05T10:00:00Z");
        OffsetDateTime convertedAt = OffsetDateTime.parse("2026-08-05T10:05:00Z");

        AccountSnapshot account =
                new AccountSnapshot(
                        accountId,
                        "New Archived Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null,
                        null,
                        archivedAt);

        TransactionSnapshot txn =
                new TransactionSnapshot(
                        txnId,
                        "expense",
                        BigDecimal.valueOf(1500),
                        "JPY",
                        LocalDate.of(2026, 8, 5),
                        accountId,
                        null,
                        null,
                        null,
                        "Converted note",
                        "posted",
                        null,
                        null,
                        null,
                        null,
                        "account_deletion_transfer",
                        originAccountId,
                        "Deleted Bank",
                        "OUTGOING",
                        originOpId,
                        convertedAt);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(txn),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of());
        when(accountRepo.findById(any()))
                .thenAnswer(
                        inv -> {
                            AccountEntity a = new AccountEntity();
                            a.setId(inv.getArgument(0));
                            a.setUserId(userId);
                            return Optional.of(a);
                        });
        when(transactionRepo.existsDuplicate(any(), any(), any(), any(), any())).thenReturn(false);

        executor.executeMergeRestore(userId, archive);

        ArgumentCaptor<AccountEntity> accountCaptor =
                ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepo, atLeastOnce()).save(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getArchivedAt()).isEqualTo(archivedAt);

        ArgumentCaptor<TransactionEntity> txnCaptor =
                ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepo, atLeastOnce()).save(txnCaptor.capture());
        TransactionEntity savedTxn = txnCaptor.getValue();
        assertThat(savedTxn.getOriginKind()).isEqualTo("account_deletion_transfer");
        assertThat(savedTxn.getOriginAccountId()).isEqualTo(originAccountId);
        assertThat(savedTxn.getOriginAccountName()).isEqualTo("Deleted Bank");
        assertThat(savedTxn.getOriginTransferDirection()).isEqualTo("OUTGOING");
        assertThat(savedTxn.getOriginOperationId()).isEqualTo(originOpId);
        assertThat(savedTxn.getOriginConvertedAt()).isEqualTo(convertedAt);
        verify(applicationEvents)
                .publishEvent(
                        new BackupRestoreReportRebuildEvent(
                                userId, false, Set.of(YearMonth.of(2026, 8))));
    }

    @Test
    @DisplayName(
            "Should publish purge-all BackupRestoreReportRebuildEvent even when CLEAN_RESTORE archive has zero transactions")
    void shouldPublishPurgeAllEventWhenCleanRestoreHasNoTransactions() {
        UUID userId = UUID.randomUUID();
        ParsedBackupArchive emptyArchive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 0, 0, 0, 0, "sha"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());

        executor.executeCleanRestore(userId, emptyArchive);

        verify(applicationEvents)
                .publishEvent(
                        new BackupRestoreReportRebuildEvent(
                                userId, true, Set.of()));
    }

    @Test
    @DisplayName(
            "Should not publish BackupRestoreReportRebuildEvent during MERGE_RESTORE when all transactions are duplicates")
    void shouldNotPublishRebuildEventWhenAllMergeTransactionsAreDuplicates() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        AccountSnapshot account =
                new AccountSnapshot(
                        accountId,
                        "Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null);
        TransactionSnapshot duplicateTxn =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(1000),
                        "JPY",
                        LocalDate.of(2026, 8, 10),
                        accountId,
                        null,
                        null,
                        "Store",
                        "Duplicate",
                        "posted",
                        null,
                        null);
        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 1, 0, 1, 0, "sha"),
                        List.of(account),
                        List.of(),
                        List.of(duplicateTxn),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of());
        when(transactionRepo.existsDuplicate(any(), any(), any(), any(), any())).thenReturn(true);

        executor.executeMergeRestore(userId, archive);

        verify(applicationEvents, never()).publishEvent(any());
    }

    @Test
    @DisplayName(
            "Should throw RESTORE_TRANSFER_ACCOUNT_CONFLICT when both transfer endpoints map to the same account during MERGE")
    void shouldRejectSameTargetTransferAfterMergeAccountMapping() {
        UUID userId = UUID.randomUUID();
        UUID archiveFromId = UUID.randomUUID();
        UUID archiveToId = UUID.randomUUID();
        UUID sharedExistingAccountId = UUID.randomUUID();

        AccountEntity existingWallet = new AccountEntity();
        existingWallet.setId(sharedExistingAccountId);
        existingWallet.setUserId(userId);
        existingWallet.setName("Shared Wallet");
        existingWallet.setCurrency("JPY");
        existingWallet.setType("cash");

        AccountSnapshot fromSnapshot =
                new AccountSnapshot(
                        archiveFromId,
                        "Shared Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null);
        // Same name + currency matches existingWallet on MERGE
        AccountSnapshot toSnapshot =
                new AccountSnapshot(
                        archiveToId,
                        "shared wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        BigDecimal.ZERO,
                        null,
                        null);

        TransactionSnapshot transfer =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "transfer",
                        BigDecimal.valueOf(5000),
                        "JPY",
                        LocalDate.of(2026, 8, 12),
                        archiveFromId,
                        archiveToId,
                        null,
                        null,
                        "Collapsed transfer",
                        "posted",
                        null,
                        null);

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 2, 0, 1, 0, "sha"),
                        List.of(fromSnapshot, toSnapshot),
                        List.of(),
                        List.of(transfer),
                        List.of());

        when(accountRepo.findByUserId(userId)).thenReturn(List.of(existingWallet));
        when(transactionRepo.existsDuplicate(any(), any(), any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> executor.executeMergeRestore(userId, archive))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex ->
                                assertThat(((RestoreTargetConflictException) ex).errorCode())
                                        .isEqualTo(
                                                RestoreTargetConflictException
                                                        .CODE_TRANSFER_ACCOUNT_CONFLICT));
    }
}
