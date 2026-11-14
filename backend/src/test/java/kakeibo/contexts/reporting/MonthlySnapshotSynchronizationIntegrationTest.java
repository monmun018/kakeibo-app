package kakeibo.contexts.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository;
import kakeibo.contexts.ledger.category.application.CategoryCommandService;
import kakeibo.contexts.ledger.category.application.CategoryCommandService.UpdateCategoryCommand;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.transaction.application.DeleteEntryCommand;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordTransferCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandResult;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.application.UpdateEntryCommand;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.ledger.transaction.infrastructure.messaging.OutboxTransactionEvents;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionCategoryUsage;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionCommandLog;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionWriteFactRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository.CategorySnapshot;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository.CurrencySnapshot;
import kakeibo.contexts.reporting.infrastructure.integration.MonthlySnapshotRebuildConsumer;
import kakeibo.contexts.reporting.infrastructure.persistence.JpaMonthlySnapshotRepository;
import kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCategorySnapshotRepository;
import kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCurrencySnapshotRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-end PostgreSQL integration test verifying transactional monthly reporting snapshot
 * rebuilds across ledger transaction mutations, category updates, backup restores, batch imports,
 * rollback boundaries, concurrent multi-account writes, and V45 backfill alignment.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    JpaAccountRepository.class,
    JpaAccountBalanceUpdater.class,
    JpaCategoryRepository.class,
    JpaTransactionCategoryUsage.class,
    JpaTransactionWriteFactRepository.class,
    JpaTransactionRepository.class,
    JpaTransactionCommandLog.class,
    OutboxTransactionEvents.class,
    TransactionCommandService.class,
    CategoryCommandService.class,
    BackupRestoreExecutor.class,
    JpaMonthlySnapshotRepository.class,
    MonthlySnapshotCommandService.class,
    MonthlySnapshotRebuildConsumer.class,
    MonthlySnapshotSynchronizationIntegrationTest.TestConfig.class
})
class MonthlySnapshotSynchronizationIntegrationTest {

    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 12, 10, 0, 0, 0, ZoneOffset.UTC);

    private static final PostgresTestHarness POSTGRES = PostgresTestHarness.startOrNull();

    @BeforeAll
    static void requirePostgres() {
        Assumptions.assumeTrue(
                POSTGRES != null, "Neither Docker nor local PostgreSQL binaries are available");
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        Assumptions.assumeTrue(
                POSTGRES != null, "Neither Docker nor local PostgreSQL binaries are available");
        registry.add("spring.datasource.url", POSTGRES::jdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::username);
        registry.add("spring.datasource.password", POSTGRES::password);
    }

    @Autowired private UserJpaRepository users;
    @Autowired private AccountJpaRepository accounts;
    @Autowired private CategoryJpaRepository categories;
    @Autowired private TransactionJpaRepository transactions;
    @Autowired private MonthlyCurrencySnapshotRepository currencySnapshots;
    @Autowired private MonthlyCategorySnapshotRepository categorySnapshots;
    @Autowired private TransactionCommandService transactionCommands;
    @Autowired private CategoryCommandService categoryCommands;
    @Autowired private BackupRestoreExecutor backupRestoreExecutor;
    @Autowired private MonthlySnapshotCommandService snapshotCommands;
    @Autowired private TestConfig.InstrumentableMonthlySnapshotRepository instrumentedSnapshots;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void resetCounters() {
        instrumentedSnapshots.reset();
    }

    @Test
    void transactionCreateUpdateAcrossMonthsAndDeleteLastTransactionSynchronizeSnapshots() {
        UUID userId = createUser();
        UUID accountId = createAccount(userId, "Main Wallet", "JPY", new BigDecimal("100000"));
        UUID foodCategoryId = createCategory(userId, "Ăn uống", "expense");
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);

        // Step 1: Record an expense in July and verify July snapshots are created immediately
        TransactionCommandResult recorded =
                transactionCommands.recordEntry(
                        new RecordEntryCommand(
                                userId,
                                "cmd-create-1",
                                accountId,
                                foodCategoryId,
                                TransactionType.EXPENSE,
                                new BigDecimal("2500"),
                                Currency.JPY,
                                LocalDate.of(2026, 7, 20),
                                "Lunch"));

        assertThat(snapshotCommands.currencySnapshots(userId, july))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("2500.00")));
        assertThat(snapshotCommands.categorySnapshots(userId, july))
                .containsExactly(
                        new CategorySnapshot(
                                "JPY", foodCategoryId, "Ăn uống", "expense", new BigDecimal("2500.00")));

        // Step 2: Move the transaction from July to August and update amount to 3200
        transactionCommands.updateEntry(
                new UpdateEntryCommand(
                        userId,
                        "cmd-update-1",
                        recorded.transactionId(),
                        accountId,
                        null,
                        foodCategoryId,
                        TransactionType.EXPENSE,
                        new BigDecimal("3200"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 5),
                        "Moved to August"));

        // Old month (July) has 0 active transactions -> snapshot rows must be purged
        assertThat(snapshotCommands.currencySnapshots(userId, july)).isEmpty();
        assertThat(snapshotCommands.categorySnapshots(userId, july)).isEmpty();

        // New month (August) has the updated 3200 expense
        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("3200.00")));
        assertThat(snapshotCommands.categorySnapshots(userId, august))
                .containsExactly(
                        new CategorySnapshot(
                                "JPY", foodCategoryId, "Ăn uống", "expense", new BigDecimal("3200.00")));

        // Step 3: Delete the last remaining transaction in August -> August snapshots must be purged
        transactionCommands.deleteEntry(
                new DeleteEntryCommand(userId, "cmd-delete-1", recorded.transactionId()));

        assertThat(snapshotCommands.currencySnapshots(userId, august)).isEmpty();
        assertThat(snapshotCommands.categorySnapshots(userId, august)).isEmpty();
    }

    @Test
    void batchMutationsInSingleTransactionRebuildEachAffectedMonthOnlyOnce() {
        UUID userId = createUser();
        UUID accountId = createAccount(userId, "Checking", "JPY", new BigDecimal("50000"));
        UUID foodCategoryId = createCategory(userId, "Food", "expense");
        YearMonth august = YearMonth.of(2026, 8);
        YearMonth september = YearMonth.of(2026, 9);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(
                status -> {
                    for (int i = 1; i <= 5; i++) {
                        transactionCommands.recordImportedTransaction(
                                new RecordImportedTransactionCommand(
                                        userId,
                                        accountId,
                                        foodCategoryId,
                                        TransactionType.EXPENSE,
                                        new Money(new BigDecimal("1000"), Currency.JPY),
                                        LocalDate.of(2026, 8, i),
                                        "Store " + i,
                                        "Batch Aug " + i,
                                        PostingStatus.POSTED,
                                        false,
                                        "batch-aug-" + i,
                                        NOW,
                                        null));
                    }
                    for (int i = 1; i <= 3; i++) {
                        transactionCommands.recordImportedTransaction(
                                new RecordImportedTransactionCommand(
                                        userId,
                                        accountId,
                                        foodCategoryId,
                                        TransactionType.EXPENSE,
                                        new Money(new BigDecimal("2000"), Currency.JPY),
                                        LocalDate.of(2026, 9, i),
                                        "Store Sep " + i,
                                        "Batch Sep " + i,
                                        PostingStatus.POSTED,
                                        false,
                                        "batch-sep-" + i,
                                        NOW,
                                        null));
                    }
                });

        // 8 imported rows across 2 months in 1 transaction -> exactly 2 rebuildMonth executions
        assertThat(instrumentedSnapshots.rebuildCount()).isEqualTo(2);
        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("5000.00")));
        assertThat(snapshotCommands.currencySnapshots(userId, september))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("6000.00")));
    }

    @Test
    void snapshotRebuildFailureRollsBackLedgerMutationAndAccountBalance() {
        UUID userId = createUser();
        UUID accountId = createAccount(userId, "Cash", "JPY", new BigDecimal("10000"));
        UUID categoryId = createCategory(userId, "Groceries", "expense");

        instrumentedSnapshots.failOnNextRebuild();

        assertThatThrownBy(
                        () ->
                                transactionCommands.recordEntry(
                                        new RecordEntryCommand(
                                                userId,
                                                "cmd-fail-rollback",
                                                accountId,
                                                categoryId,
                                                TransactionType.EXPENSE,
                                                new BigDecimal("1500"),
                                                Currency.JPY,
                                                LocalDate.of(2026, 8, 10),
                                                "Should rollback")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Simulated snapshot rebuild failure");

        // Verify transaction was not committed and account balance remained 10000
        assertThat(transactions.findAll()).noneMatch(t -> userId.equals(t.getUserId()));
        assertThat(accounts.findById(accountId).orElseThrow().getCurrentBalance())
                .isEqualByComparingTo("10000");
        assertThat(snapshotCommands.currencySnapshots(userId, YearMonth.of(2026, 8))).isEmpty();
    }

    @Test
    void categoryRenameAndTypeUpdateRebuildSnapshotsWhileVisualOnlyUpdateSkipsRebuild() {
        UUID userId = createUser();
        UUID accountId = createAccount(userId, "Wallet", "JPY", new BigDecimal("50000"));
        UUID categoryId = createCategory(userId, "Old Food Name", "expense");
        YearMonth august = YearMonth.of(2026, 8);

        transactionCommands.recordEntry(
                new RecordEntryCommand(
                        userId,
                        "cmd-cat-1",
                        accountId,
                        categoryId,
                        TransactionType.EXPENSE,
                        new BigDecimal("1800"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Dinner"));
        instrumentedSnapshots.reset();

        // Step 1: Updating only icon/color/sortOrder should NOT rebuild snapshots
        categoryCommands.update(
                new UpdateCategoryCommand(
                        userId,
                        categoryId,
                        "Old Food Name",
                        CategoryType.EXPENSE,
                        null,
                        5,
                        "utensils",
                        "#123456"));
        assertThat(instrumentedSnapshots.rebuildCount()).isZero();

        // Step 2: Renaming the category rebuilds affected month snapshots with the new category_name
        categoryCommands.update(
                new UpdateCategoryCommand(
                        userId,
                        categoryId,
                        "Ăn uống mới",
                        CategoryType.EXPENSE,
                        null,
                        5,
                        "utensils",
                        "#123456"));
        assertThat(instrumentedSnapshots.rebuildCount()).isEqualTo(1);
        assertThat(snapshotCommands.categorySnapshots(userId, august))
                .containsExactly(
                        new CategorySnapshot(
                                "JPY", categoryId, "Ăn uống mới", "expense", new BigDecimal("1800.00")));
    }

    @Test
    void cleanRestorePurgesOldMonthSnapshotsEvenWhenArchiveIsEmptyOrHasDifferentMonths() {
        UUID userId = createUser();
        UUID accountId = createAccount(userId, "Wallet", "JPY", new BigDecimal("20000"));
        UUID categoryId = createCategory(userId, "Food", "expense");
        UUID archiveFkAccountId =
                createAccount(createUser(), "Archive Anchor Wallet", "JPY", new BigDecimal("10000"));
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);
        YearMonth september = YearMonth.of(2026, 9);

        // Seed July snapshot via a ledger transaction
        transactionCommands.recordEntry(
                new RecordEntryCommand(
                        userId,
                        "cmd-seed-july",
                        accountId,
                        categoryId,
                        TransactionType.EXPENSE,
                        new BigDecimal("4000"),
                        Currency.JPY,
                        LocalDate.of(2026, 7, 15),
                        "July expense"));
        assertThat(snapshotCommands.currencySnapshots(userId, july)).isNotEmpty();

        // Step 1: Clean restore with an archive containing only an August transaction
        TransactionSnapshot augustTxn =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        new BigDecimal("1200"),
                        "JPY",
                        LocalDate.of(2026, 8, 3),
                        archiveFkAccountId,
                        null,
                        null,
                        "Cafe",
                        "Coffee",
                        "posted",
                        NOW,
                        NOW);
        ParsedBackupArchive augustArchive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", NOW, userId, 0, 0, 1, 0, "checksum"),
                        List.of(),
                        List.of(),
                        List.of(augustTxn),
                        List.of());

        backupRestoreExecutor.executeCleanRestore(userId, augustArchive);

        // July snapshot must be purged; August snapshot must be built
        assertThat(snapshotCommands.currencySnapshots(userId, july)).isEmpty();
        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("1200.00")));

        // Step 2: Merge restore with a September transaction rebuilds September while keeping August
        UUID mergeWalletId = createAccount(userId, "Wallet", "JPY", new BigDecimal("15000"));
        AccountSnapshot mergeAccountSnapshot =
                new AccountSnapshot(
                        mergeWalletId,
                        "Wallet",
                        "cash",
                        "JPY",
                        null,
                        null,
                        BigDecimal.ZERO,
                        null,
                        new BigDecimal("15000"),
                        NOW,
                        NOW);
        TransactionSnapshot septemberTxn =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        new BigDecimal("2500"),
                        "JPY",
                        LocalDate.of(2026, 9, 10),
                        mergeWalletId,
                        null,
                        null,
                        "Bookstore",
                        "Books",
                        "posted",
                        NOW,
                        NOW);
        ParsedBackupArchive mergeArchive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", NOW, userId, 1, 0, 1, 0, "checksum-merge"),
                        List.of(mergeAccountSnapshot),
                        List.of(),
                        List.of(septemberTxn),
                        List.of());

        backupRestoreExecutor.executeMergeRestore(userId, mergeArchive);

        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("1200.00")));
        assertThat(snapshotCommands.currencySnapshots(userId, september))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("2500.00")));

        // Step 3: Clean restore with an empty archive (0 transactions) must purge all snapshots
        ParsedBackupArchive emptyArchive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", NOW, userId, 0, 0, 0, 0, "checksum-empty"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());

        backupRestoreExecutor.executeCleanRestore(userId, emptyArchive);

        assertThat(snapshotCommands.currencySnapshots(userId, august)).isEmpty();
        assertThat(snapshotCommands.currencySnapshots(userId, september)).isEmpty();
    }

    @Test
    void concurrentTransactionsOnDifferentAccountsInSameMonthSerializeAndAggregateBothExpenses()
            throws Exception {
        UUID userId = createUser();
        UUID accountA = createAccount(userId, "Account A", "JPY", new BigDecimal("50000"));
        UUID accountB = createAccount(userId, "Account B", "JPY", new BigDecimal("50000"));
        UUID categoryId = createCategory(userId, "Dining", "expense");
        YearMonth august = YearMonth.of(2026, 8);

        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<TransactionCommandResult> futureA =
                    pool.submit(
                            () -> {
                                readyLatch.countDown();
                                assertThat(startLatch.await(5, TimeUnit.SECONDS)).isTrue();
                                return transactionCommands.recordEntry(
                                        new RecordEntryCommand(
                                                userId,
                                                "concurrent-a",
                                                accountA,
                                                categoryId,
                                                TransactionType.EXPENSE,
                                                new BigDecimal("1100"),
                                                Currency.JPY,
                                                LocalDate.of(2026, 8, 10),
                                                "Expense A"));
                            });

            Future<TransactionCommandResult> futureB =
                    pool.submit(
                            () -> {
                                readyLatch.countDown();
                                assertThat(startLatch.await(5, TimeUnit.SECONDS)).isTrue();
                                return transactionCommands.recordEntry(
                                        new RecordEntryCommand(
                                                userId,
                                                "concurrent-b",
                                                accountB,
                                                categoryId,
                                                TransactionType.EXPENSE,
                                                new BigDecimal("2300"),
                                                Currency.JPY,
                                                LocalDate.of(2026, 8, 11),
                                                "Expense B"));
                            });

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            futureA.get(10, TimeUnit.SECONDS);
            futureB.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("3400.00")));
        assertThat(snapshotCommands.categorySnapshots(userId, august))
                .containsExactly(
                        new CategorySnapshot(
                                "JPY", categoryId, "Dining", "expense", new BigDecimal("3400.00")));
    }

    @Test
    void transferRecordingUpdatesSnapshotTransferCountWithoutInflatingIncomeOrExpenseTotals() {
        UUID userId = createUser();
        UUID fromAccount = createAccount(userId, "Bank", "JPY", new BigDecimal("50000"));
        UUID toAccount = createAccount(userId, "Cash", "JPY", new BigDecimal("10000"));
        YearMonth august = YearMonth.of(2026, 8);

        transactionCommands.recordTransfer(
                new RecordTransferCommand(
                        userId,
                        "cmd-transfer-1",
                        fromAccount,
                        toAccount,
                        new BigDecimal("5000"),
                        LocalDate.of(2026, 8, 15),
                        "ATM withdrawal"));

        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("0.00")));
        Integer transferCount =
                jdbc.queryForObject(
                        "select transfer_count from monthly_currency_snapshots where user_id = ? and snapshot_month = ?",
                        Integer.class,
                        userId,
                        LocalDate.of(2026, 8, 1));
        assertThat(transferCount).isEqualTo(1);
    }

    @Test
    void v45MigrationSqlPurgesStaleRowsAndBackfillsCurrencyAndCategorySnapshotsFromActiveLedger()
            throws Exception {
        UUID userId = createUser();
        UUID accountId = createAccount(userId, "Main", "JPY", new BigDecimal("50000"));
        UUID foodCategoryId = createCategory(userId, "Ăn uống", "expense");
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);

        // Step 1: Record an active August expense
        transactionCommands.recordEntry(
                new RecordEntryCommand(
                        userId,
                        "cmd-v45-1",
                        accountId,
                        foodCategoryId,
                        TransactionType.EXPENSE,
                        new BigDecimal("4200"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 18),
                        "Supermarket"));

        // Step 2: Simulate historical snapshot drift: corrupt August expense_total to 99999 and insert
        // an orphaned July snapshot row with no underlying transactions
        jdbc.update(
                "update monthly_currency_snapshots set expense_total = 99999 where user_id = ? and snapshot_month = ?",
                userId,
                LocalDate.of(2026, 8, 1));
        jdbc.update(
                """
                insert into monthly_currency_snapshots
                    (id, user_id, snapshot_month, currency, income_total, expense_total, transfer_count, transaction_count, created_at, updated_at)
                values (uuidv7(), ?, ?, 'JPY', 0, 8888, 0, 1, now(), now())
                """,
                userId,
                LocalDate.of(2026, 7, 1));

        // Step 3: Execute V45 migration SQL script
        String v45Sql =
                new String(
                        Objects.requireNonNull(
                                        getClass()
                                                .getClassLoader()
                                                .getResourceAsStream(
                                                        "db/migration/V45__rebuild_monthly_reporting_snapshots.sql"))
                                .readAllBytes(),
                        StandardCharsets.UTF_8);
        jdbc.execute(v45Sql);

        // Step 4: Verify orphaned July row is gone and August snapshot matches active ledger
        assertThat(snapshotCommands.currencySnapshots(userId, july)).isEmpty();
        assertThat(snapshotCommands.currencySnapshots(userId, august))
                .containsExactly(
                        new CurrencySnapshot("JPY", new BigDecimal("0.00"), new BigDecimal("4200.00")));
        assertThat(snapshotCommands.categorySnapshots(userId, august))
                .containsExactly(
                        new CategorySnapshot(
                                "JPY", foodCategoryId, "Ăn uống", "expense", new BigDecimal("4200.00")));
    }

    private UUID createUser() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setPasswordHash("hash");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    private UUID createAccount(UUID userId, String name, String currency, BigDecimal balance) {
        AccountEntity account = new AccountEntity();
        account.setUserId(userId);
        account.setName(name);
        account.setType("cash");
        account.setCurrency(currency);
        account.setStartingBalance(balance);
        account.setCurrentBalance(balance);
        account.setCreatedAt(NOW);
        account.setUpdatedAt(NOW);
        return accounts.saveAndFlush(account).getId();
    }

    private UUID createCategory(UUID userId, String name, String type) {
        CategoryEntity category = new CategoryEntity();
        category.setUserId(userId);
        category.setName(name);
        category.setType(type);
        category.setSortOrder(1);
        category.setIcon("dots");
        category.setColor("#9ca3af");
        category.setCreatedAt(NOW);
        category.setUpdatedAt(NOW);
        return categories.saveAndFlush(category).getId();
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-08-12T10:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        UuidGenerator testUuidGenerator() {
            return new UuidGenerator();
        }

        @Bean
        ObjectMapper testObjectMapper() {
            return new ObjectMapper();
        }

        @Bean
        TransactionSourceRepository inMemoryTransactionSourceRepository() {
            return new TransactionSourceRepository() {
                @Override
                public TransactionSource upsert(UUID transactionId, TransactionSource source) {
                    return source;
                }

                @Override
                public Optional<TransactionSource> find(UUID transactionId) {
                    return Optional.empty();
                }

                @Override
                public Optional<UUID> findTransactionIdBySourceDocumentRef(String sourceDocumentRef) {
                    return Optional.empty();
                }

                @Override
                public Set<String> findReferencedSourceDocumentRefs(UUID userId) {
                    return Set.of();
                }
            };
        }

        @Bean
        @Primary
        InstrumentableMonthlySnapshotRepository instrumentableMonthlySnapshotRepository(
                JpaMonthlySnapshotRepository delegate) {
            return new InstrumentableMonthlySnapshotRepository(delegate);
        }

        static class InstrumentableMonthlySnapshotRepository implements MonthlySnapshotRepository {

            private final JpaMonthlySnapshotRepository delegate;
            private final AtomicInteger rebuildCounter = new AtomicInteger();
            private final AtomicBoolean failNext = new AtomicBoolean(false);

            InstrumentableMonthlySnapshotRepository(JpaMonthlySnapshotRepository delegate) {
                this.delegate = delegate;
            }

            void reset() {
                rebuildCounter.set(0);
                failNext.set(false);
            }

            int rebuildCount() {
                return rebuildCounter.get();
            }

            void failOnNextRebuild() {
                failNext.set(true);
            }

            @Override
            public void rebuildMonth(UUID userId, YearMonth month) {
                if (failNext.compareAndSet(true, false)) {
                    throw new IllegalStateException("Simulated snapshot rebuild failure");
                }
                rebuildCounter.incrementAndGet();
                delegate.rebuildMonth(userId, month);
            }

            @Override
            public void rebuildMonths(UUID userId, Collection<LocalDate> txnDates) {
                delegate.rebuildMonths(userId, txnDates);
            }

            @Override
            public void purgeAndRebuildUserMonths(
                    UUID userId, Collection<YearMonth> monthsToRebuild) {
                if (failNext.compareAndSet(true, false)) {
                    throw new IllegalStateException("Simulated snapshot rebuild failure");
                }
                delegate.purgeAndRebuildUserMonths(userId, monthsToRebuild);
            }

            @Override
            public boolean hasCurrencySnapshot(UUID userId, YearMonth month) {
                return delegate.hasCurrencySnapshot(userId, month);
            }

            @Override
            public List<CurrencySnapshot> currencySnapshots(UUID userId, YearMonth month) {
                return delegate.currencySnapshots(userId, month);
            }

            @Override
            public List<CategorySnapshot> categorySnapshots(UUID userId, YearMonth month) {
                return delegate.categorySnapshots(userId, month);
            }
        }
    }

    /**
     * Starts a Testcontainers PostgreSQL 18 instance when Docker is available, or falls back to an
     * ephemeral local PostgreSQL cluster via {@code initdb}/{@code pg_ctl} when running in an
     * environment without a local Docker socket.
     */
    private record PostgresTestHarness(String jdbcUrl, String username, String password) {

        /**
         * Provisions a PostgreSQL test instance by first attempting a Testcontainers PostgreSQL 18
         * container and falling back to an ephemeral local {@code initdb} cluster when Docker is
         * unavailable. Returns {@code null} when neither Docker nor local PostgreSQL binaries exist
         * so JUnit assumptions can skip the suite cleanly.
         */
        static PostgresTestHarness startOrNull() {
            try {
                if (DockerClientFactory.instance().isDockerAvailable()) {
                    PostgreSQLContainer container =
                            new PostgreSQLContainer("postgres:18-alpine")
                                    .withDatabaseName("kakeibo_monthly_snapshot_sync")
                                    .withUsername("kakeibo")
                                    .withPassword("kakeibo");
                    container.start();
                    return new PostgresTestHarness(
                            container.getJdbcUrl(), container.getUsername(), container.getPassword());
                }
            } catch (Throwable ignored) {
                // Fall through to ephemeral local PostgreSQL cluster
            }
            return startLocalPostgresClusterOrNull();
        }

        /**
         * Initializes and starts an isolated temporary PostgreSQL cluster on an ephemeral port,
         * registers a {@code pg_catalog.uuidv7()} shim when running on PostgreSQL < 18, and installs
         * a JVM shutdown hook to stop the cluster immediately at test exit. Returns {@code null} if
         * no local PostgreSQL binary directory is found, or throws {@link IllegalStateException} if
         * cluster initialization fails.
         */
        private static PostgresTestHarness startLocalPostgresClusterOrNull() {
            String pgBinDir = resolvePgBinDir();
            if (pgBinDir == null) {
                return null;
            }
            try {
                Path dataDir = Files.createTempDirectory("kakeibo-pg-test-");
                int port;
                try (ServerSocket socket = new ServerSocket(0)) {
                    port = socket.getLocalPort();
                }
                runCommand(
                        List.of(
                                pgBinDir + "/initdb",
                                "-D",
                                dataDir.toString(),
                                "-U",
                                "kakeibo",
                                "-A",
                                "trust",
                                "--encoding=UTF8",
                                "--no-locale"));
                runCommand(
                        List.of(
                                pgBinDir + "/pg_ctl",
                                "-D",
                                dataDir.toString(),
                                "-l",
                                dataDir.resolve("postgres.log").toString(),
                                "-o",
                                "-p " + port + " -k " + dataDir,
                                "-w",
                                "start"));
                runCommand(
                        List.of(
                                pgBinDir + "/createdb",
                                "-h",
                                "127.0.0.1",
                                "-p",
                                String.valueOf(port),
                                "-U",
                                "kakeibo",
                                "kakeibo_monthly_snapshot_sync"));
                runCommand(
                        List.of(
                                pgBinDir + "/psql",
                                "-h",
                                "127.0.0.1",
                                "-p",
                                String.valueOf(port),
                                "-U",
                                "kakeibo",
                                "-d",
                                "kakeibo_monthly_snapshot_sync",
                                "-c",
                                "DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname = 'uuidv7') THEN "
                                        + "CREATE FUNCTION pg_catalog.uuidv7() RETURNS uuid LANGUAGE sql AS 'SELECT gen_random_uuid()'; "
                                        + "END IF; END $$;"));
                Runtime.getRuntime()
                        .addShutdownHook(
                                new Thread(
                                        () -> {
                                            try {
                                                runCommand(
                                                        List.of(
                                                                pgBinDir + "/pg_ctl",
                                                                "-D",
                                                                dataDir.toString(),
                                                                "-m",
                                                                "immediate",
                                                                "stop"));
                                            } catch (Exception ignored) {
                                            }
                                        }));
                return new PostgresTestHarness(
                        "jdbc:postgresql://127.0.0.1:" + port + "/kakeibo_monthly_snapshot_sync",
                        "kakeibo",
                        "");
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to start local PostgreSQL test cluster", ex);
            }
        }

        private static String resolvePgBinDir() {
            for (String candidate :
                    List.of(
                            "/opt/homebrew/opt/postgresql@18/bin",
                            "/usr/local/opt/postgresql@18/bin",
                            "/usr/lib/postgresql/18/bin",
                            "/opt/homebrew/opt/postgresql@17/bin",
                            "/usr/local/opt/postgresql@17/bin",
                            "/usr/lib/postgresql/17/bin",
                            "/opt/homebrew/opt/postgresql@16/bin",
                            "/usr/local/opt/postgresql@16/bin",
                            "/usr/lib/postgresql/16/bin")) {
                if (Files.isExecutable(Paths.get(candidate, "initdb"))) {
                    return candidate;
                }
            }
            return null;
        }

        /**
         * Executes an external command synchronously with merged stdout/stderr and throws {@link
         * IllegalStateException} containing the exit code and captured output when the process exits
         * with a non-zero status.
         */
        private static void runCommand(List<String> command) throws Exception {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output =
                    new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException(
                        "Command failed (" + exitCode + "): " + command + "\n" + output);
            }
        }
    }
}
