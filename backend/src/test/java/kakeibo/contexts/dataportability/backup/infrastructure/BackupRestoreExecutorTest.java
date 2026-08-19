package kakeibo.contexts.dataportability.backup.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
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
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BackupRestoreExecutorTest {

  private AccountJpaRepository accountRepo;
  private CategoryJpaRepository categoryRepo;
  private TransactionJpaRepository transactionRepo;
  private BudgetJpaRepository budgetRepo;
  private BackupRestoreExecutor executor;

  @BeforeEach
  void setUp() {
    accountRepo = mock(AccountJpaRepository.class);
    categoryRepo = mock(CategoryJpaRepository.class);
    transactionRepo = mock(TransactionJpaRepository.class);
    budgetRepo = mock(BudgetJpaRepository.class);
    when(accountRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(transactionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(budgetRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    executor = new BackupRestoreExecutor(accountRepo, categoryRepo, transactionRepo, budgetRepo);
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
    verify(transactionRepo, atLeastOnce()).save(any(TransactionEntity.class));
    verify(budgetRepo, atLeastOnce()).save(any(BudgetEntity.class));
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
}
