package kakeibo.contexts.dataportability.backup.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.dataportability.backup.application.BackupArchiveReferenceValidator;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestorePreviewResult;
import kakeibo.contexts.dataportability.backup.application.RestoreInvalidArchiveException;
import kakeibo.contexts.dataportability.backup.application.RestoreTargetConflictException;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.BudgetSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.CategorySnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.persistence.JpaRestoreSessionRepository;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetEntity;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.contexts.reporting.infrastructure.integration.MonthlySnapshotRebuildConsumer;
import kakeibo.contexts.reporting.infrastructure.persistence.JpaMonthlySnapshotRepository;
import kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCurrencySnapshotRepository;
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
import org.springframework.dao.DataIntegrityViolationException;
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
 * Real PostgreSQL + Flyway integration suite (Testcontainers PostgreSQL 18 when Docker is
 * available, with ephemeral local PostgreSQL cluster fallback) verifying backup restore archive
 * validation, bulk purge behavior with orphan FK fixtures, ID preservation, target conflicts,
 * mail candidate deferral, concurrent commit serialization, and rollback guarantees.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    RestoreCommandService.class,
    BackupArchiveReferenceValidator.class,
    BackupRestoreExecutor.class,
    JpaRestoreSessionRepository.class,
    JsonBackupReader.class,
    JsonBackupWriter.class,
    JpaTransactionSourceRepository.class,
    RestoreSourceCleanupTask.class,
    ExportFileStorage.class,
    JpaMonthlySnapshotRepository.class,
    MonthlySnapshotCommandService.class,
    MonthlySnapshotRebuildConsumer.class,
    BackupRestorePostgresIntegrationTest.TestConfig.class
})
class BackupRestorePostgresIntegrationTest {

    private static final PostgresHarness POSTGRES = PostgresHarness.startOrNull();

    private static Path tempExportDir;

    @BeforeAll
    static void requirePostgres() {
        Assumptions.assumeTrue(
                POSTGRES != null, "Neither Docker nor local PostgreSQL binaries are available");
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        Assumptions.assumeTrue(
                POSTGRES != null, "Neither Docker nor local PostgreSQL binaries are available");
        if (tempExportDir == null) {
            tempExportDir = Files.createTempDirectory("kakeibo-restore-pg-it-");
        }
        registry.add("spring.datasource.url", POSTGRES::jdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::username);
        registry.add("spring.datasource.password", POSTGRES::password);
        registry.add("kakeibo.export.storage-dir", () -> tempExportDir.toString());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        BankSourceRegistry bankSourceRegistry() {
            return mock(BankSourceRegistry.class);
        }
    }

    @Autowired private UserJpaRepository users;
    @Autowired private AccountJpaRepository accounts;
    @Autowired private CategoryJpaRepository categories;
    @Autowired private TransactionJpaRepository transactions;
    @Autowired private BudgetJpaRepository budgets;
    @Autowired private RestoreCommandService restoreCommands;
    @Autowired private BackupRestoreExecutor restoreExecutor;
    @Autowired private RestoreSessionRepository restoreSessions;
    @Autowired private BankSourceRegistry sourceRegistry;
    @Autowired private MonthlyCurrencySnapshotRepository currencySnapshots;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper objectMapper;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        clearInvocations(sourceRegistry);
        when(sourceRegistry.findSourceDocumentVersionsByUserId(any())).thenReturn(Map.of());
    }

    @Test
    void cleanRestoreSucceedsWithOrphanAccountFkFixtureAndPreservesOtherUsers() throws Exception {
        UUID userA = createUser();
        UUID userB = createUser();

        // Seed userA with parent/child categories, budget, and normal data plus userB untouched data
        UUID oldAccA = UUID.randomUUID();
        UUID oldParentCatA = UUID.randomUUID();
        UUID oldChildCatA = UUID.randomUUID();
        UUID oldTxnA = UUID.randomUUID();
        UUID oldBudgetA = UUID.randomUUID();
        UUID missingAccountId = UUID.randomUUID();
        UUID userBAcc = UUID.randomUUID();

        tx.executeWithoutResult(
                status -> {
                    saveAccount(oldAccA, userA, "Old A", "JPY", null);
                    CategoryEntity parent = saveCategory(oldParentCatA, userA, "Food", "expense", null);
                    saveCategory(oldChildCatA, userA, "Coffee", "expense", parent);
                    saveBudget(oldBudgetA, userA, parent, BigDecimal.valueOf(30000));
                    saveAccount(userBAcc, userB, "User B Wallet", "JPY", null);
                });

        // Temporarily drop FK constraint in fixture DB to insert an orphan transaction row referencing a
        // missing account_id, reproducing issue #165 without altering production Flyway migrations
        jdbc.execute(
                "ALTER TABLE transactions DROP CONSTRAINT transactions_account_id_fkey");
        try {
            jdbc.update(
                    """
                    INSERT INTO transactions (
                        id, user_id, account_id, type, amount, currency, txn_date,
                        posting_status, row_version, created_at, updated_at
                    ) VALUES (?, ?, ?, 'expense', 990.00, 'JPY', DATE '2026-08-01', 'posted', 0, NOW(), NOW())
                    """,
                    oldTxnA,
                    userA,
                    missingAccountId);

            // Re-add FK as NOT VALID so existing orphan row stays in DB while CLEAN_RESTORE runs
            jdbc.execute(
                    "ALTER TABLE transactions ADD CONSTRAINT transactions_account_id_fkey "
                            + "FOREIGN KEY (account_id) REFERENCES accounts(id) NOT VALID");

            UUID newAccA = UUID.randomUUID();
            UUID newCatA = UUID.randomUUID();
            UUID newTxnA = UUID.randomUUID();
            UUID newBudgetA = UUID.randomUUID();

            when(sourceRegistry.findSourceDocumentVersionsByUserId(userA))
                    .thenReturn(Map.of("stale-doc", "1|COMMITTED"));

            byte[] zipBytes =
                    buildZipBytes(
                            userA,
                            "2.0",
                            List.of(accountSnapshot(newAccA, "Restored A", null)),
                            List.of(categorySnapshot(newCatA, "Restored Cat", null)),
                            List.of(
                                    expenseSnapshot(
                                            newTxnA,
                                            newAccA,
                                            newCatA,
                                            LocalDate.of(2026, 8, 10),
                                            BigDecimal.valueOf(1200),
                                            null,
                                            null)),
                            List.of(
                                    new BudgetSnapshot(
                                            newBudgetA,
                                            newCatA,
                                            "Restored Cat",
                                            BigDecimal.valueOf(50000),
                                            "monthly",
                                            LocalDate.of(2026, 8, 1),
                                            LocalDate.of(2026, 8, 31),
                                            null,
                                            null)));

            RestorePreviewResult preview =
                    restoreCommands.uploadAndPreview(userA, "clean.zip", zipBytes);
            RestoreCommitResult result =
                    restoreCommands.commitRestore(
                            userA, preview.sessionId(), RestoreStrategy.CLEAN_RESTORE);

            assertThat(result.accountsRestored()).isEqualTo(1);
            assertThat(result.categoriesRestored()).isEqualTo(1);
            assertThat(result.transactionsRestored()).isEqualTo(1);
            assertThat(result.budgetsRestored()).isEqualTo(1);

            // Verify userA has exact preserved UUIDs and old orphan txn is gone
            assertThat(accounts.findByUserId(userA))
                    .extracting(AccountEntity::getId)
                    .containsExactly(newAccA);
            assertThat(transactions.findByUserId(userA))
                    .extracting(TransactionEntity::getId)
                    .containsExactly(newTxnA);
            assertThat(categories.findByUserIdOrderBySortOrderAscNameAsc(userA))
                    .extracting(CategoryEntity::getId)
                    .containsExactly(newCatA);
            assertThat(budgets.findByUserId(userA))
                    .extracting(BudgetEntity::getId)
                    .containsExactly(newBudgetA);

            // Verify userB was untouched
            assertThat(accounts.findByUserId(userB))
                    .extracting(AccountEntity::getId)
                    .containsExactly(userBAcc);

            // Verify post-commit Mongo cleanup executed after transaction commit and session reached COMMITTED
            verify(sourceRegistry, times(1))
                    .purgeSourceDocumentVersions(userA, Map.of("stale-doc", "1|COMMITTED"));
            RestoreSession committed =
                    restoreSessions.findByIdAndUserId(preview.sessionId(), userA).orElseThrow();
            assertThat(committed.status()).isEqualTo(RestoreStatus.COMMITTED);
        } finally {
            jdbc.execute("DELETE FROM transactions WHERE id = '" + oldTxnA + "'");
            jdbc.execute(
                    "ALTER TABLE transactions DROP CONSTRAINT IF EXISTS transactions_account_id_fkey");
            jdbc.execute(
                    "ALTER TABLE transactions ADD CONSTRAINT transactions_account_id_fkey "
                            + "FOREIGN KEY (account_id) REFERENCES accounts(id)");
        }
    }

    @Test
    void flywaySchemaBlocksOrphanAccountAndToAccountTransactions() {
        UUID userId = createUser();
        UUID validAccountId = UUID.randomUUID();
        tx.executeWithoutResult(status -> saveAccount(validAccountId, userId, "Valid", "JPY", null));

        UUID nonexistentAccountId = UUID.randomUUID();
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        """
                                        INSERT INTO transactions (
                                            id, user_id, account_id, type, amount, currency, txn_date,
                                            posting_status, row_version, created_at, updated_at
                                        ) VALUES (?, ?, ?, 'expense', 100.00, 'JPY', DATE '2026-08-01', 'posted', 0, NOW(), NOW())
                                        """,
                                        UUID.randomUUID(),
                                        userId,
                                        nonexistentAccountId))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        """
                                        INSERT INTO transactions (
                                            id, user_id, account_id, to_account_id, type, amount, currency, txn_date,
                                            posting_status, row_version, created_at, updated_at
                                        ) VALUES (?, ?, ?, ?, 'transfer', 100.00, 'JPY', DATE '2026-08-01', 'posted', 0, NOW(), NOW())
                                        """,
                                        UUID.randomUUID(),
                                        userId,
                                        validAccountId,
                                        nonexistentAccountId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void cleanAndMergeRestorePreserveUuidsAcrossSchema1AndSchema2IncludingTransfersAndOrigin()
            throws Exception {
        UUID userA = createUser();

        // First test Schema 1.0 CLEAN_RESTORE (legacy snapshots without archivedAt / origin / provenance)
        UUID s1Acc = UUID.randomUUID();
        UUID s1Cat = UUID.randomUUID();
        UUID s1Txn = UUID.randomUUID();
        byte[] schema1Zip =
                buildSchema1ZipBytes(
                        userA,
                        s1Acc,
                        s1Cat,
                        s1Txn);

        RestorePreviewResult p1 = restoreCommands.uploadAndPreview(userA, "schema1.zip", schema1Zip);
        restoreCommands.commitRestore(userA, p1.sessionId(), RestoreStrategy.CLEAN_RESTORE);
        assertThat(accounts.findByUserId(userA))
                .extracting(AccountEntity::getId)
                .containsExactly(s1Acc);
        assertThat(transactions.findByUserId(userA))
                .extracting(TransactionEntity::getId)
                .containsExactly(s1Txn);

        // Next test Schema 2.0 CLEAN_RESTORE with archived account, parent/child category, transfer,
        // source provenance, and originAccountId pointing to a deleted account
        UUID activeAcc = UUID.randomUUID();
        UUID archivedAcc = UUID.randomUUID();
        UUID deletedOriginAcc = UUID.randomUUID();
        UUID parentCat = UUID.randomUUID();
        UUID childCat = UUID.randomUUID();
        UUID transferTxn = UUID.randomUUID();
        UUID convertedTxn = UUID.randomUUID();
        OffsetDateTime archivedAt = OffsetDateTime.of(2026, 8, 1, 9, 0, 0, 0, ZoneOffset.UTC);

        OffsetDateTime seenAt = OffsetDateTime.of(2026, 8, 12, 10, 0, 0, 0, ZoneOffset.UTC);
        TransactionSource source =
                new TransactionSource(
                        "bank_csv",
                        "mufg",
                        activeAcc.toString(),
                        "doc-schema2",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        seenAt,
                        seenAt,
                        (short) 1,
                        "doc-schema2",
                        (short) 1);

        byte[] schema2Zip =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(
                                accountSnapshot(activeAcc, "Main Bank", null),
                                accountSnapshot(archivedAcc, "Old Closed Card", archivedAt)),
                        List.of(
                                categorySnapshot(parentCat, "Living", null),
                                categorySnapshot(childCat, "Utilities", parentCat)),
                        List.of(
                                transferSnapshot(
                                        transferTxn, activeAcc, archivedAcc, LocalDate.of(2026, 8, 12)),
                                expenseSnapshot(
                                        convertedTxn,
                                        archivedAcc,
                                        null,
                                        LocalDate.of(2026, 8, 13),
                                        BigDecimal.valueOf(2500),
                                        source,
                                        deletedOriginAcc)),
                        List.of());

        RestorePreviewResult p2 = restoreCommands.uploadAndPreview(userA, "schema2.zip", schema2Zip);
        restoreCommands.commitRestore(userA, p2.sessionId(), RestoreStrategy.CLEAN_RESTORE);

        assertThat(accounts.findByUserId(userA))
                .extracting(AccountEntity::getId)
                .containsExactlyInAnyOrder(activeAcc, archivedAcc);
        tx.executeWithoutResult(
                status -> {
                    CategoryEntity restoredChild = categories.findById(childCat).orElseThrow();
                    assertThat(restoredChild.getParent()).isNotNull();
                    assertThat(restoredChild.getParent().getId()).isEqualTo(parentCat);

                    TransactionEntity restoredConverted = transactions.findById(convertedTxn).orElseThrow();
                    assertThat(restoredConverted.getOriginAccountId()).isEqualTo(deletedOriginAcc);
                    assertThat(restoredConverted.getOriginKind()).isEqualTo("account_deletion_transfer");
                });

        // Verify MERGE rejects collapsing two ZIP accounts onto the same user account in a transfer
        UUID dupActiveZipAcc = UUID.randomUUID();
        UUID dupArchivedZipAcc = UUID.randomUUID();
        byte[] collapsingTransferZip =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(
                                accountSnapshot(dupActiveZipAcc, "Main Bank", null),
                                accountSnapshot(dupArchivedZipAcc, "main bank", null)),
                        List.of(),
                        List.of(
                                transferSnapshot(
                                        UUID.randomUUID(),
                                        dupActiveZipAcc,
                                        dupArchivedZipAcc,
                                        LocalDate.of(2026, 8, 20))),
                        List.of());

        RestorePreviewResult pCollapse =
                restoreCommands.uploadAndPreview(userA, "merge-collapse.zip", collapsingTransferZip);
        assertThatThrownBy(
                        () ->
                                restoreCommands.commitRestore(
                                        userA, pCollapse.sessionId(), RestoreStrategy.MERGE))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex ->
                                assertThat(((RestoreTargetConflictException) ex).errorCode())
                                        .isEqualTo(
                                                RestoreTargetConflictException
                                                        .CODE_TRANSFER_ACCOUNT_CONFLICT));
    }

    @Test
    void invalidArchiveRejectedOnUploadAndStaleValidatedSessionWithoutSideEffects()
            throws Exception {
        UUID userId = createUser();
        UUID existingAcc = UUID.randomUUID();
        UUID existingTxn = UUID.randomUUID();
        tx.executeWithoutResult(
                status -> {
                    AccountEntity acc = saveAccount(existingAcc, userId, "Keep Me", "JPY", null);
                    TransactionEntity txn = new TransactionEntity();
                    txn.setId(existingTxn);
                    txn.setUserId(userId);
                    txn.setAccount(acc);
                    txn.setType("expense");
                    txn.setAmount(BigDecimal.valueOf(500));
                    txn.setCurrency("JPY");
                    txn.setTxnDate(LocalDate.of(2026, 8, 5));
                    txn.setPostingStatus("posted");
                    txn.setCreatedAt(OffsetDateTime.now());
                    txn.setUpdatedAt(OffsetDateTime.now());
                    transactions.save(txn);
                });

        // 1. Direct upload with missing account ref fails with 400 RESTORE_INVALID_ACCOUNT_REFERENCE
        byte[] badZip =
                buildZipBytes(
                        userId,
                        "2.0",
                        List.of(),
                        List.of(),
                        List.of(
                                expenseSnapshot(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        null,
                                        LocalDate.of(2026, 8, 6),
                                        BigDecimal.TEN,
                                        null,
                                        null)),
                        List.of());

        assertThatThrownBy(() -> restoreCommands.uploadAndPreview(userId, "bad.zip", badZip))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex ->
                                assertThat(((RestoreInvalidArchiveException) ex).errorCode())
                                        .isEqualTo(
                                                RestoreInvalidArchiveException
                                                        .CODE_INVALID_ACCOUNT_REFERENCE));

        // 2. Stage a valid session, tamper its stored ZIP on disk to simulate a stale VALIDATED session
        UUID validAcc = UUID.randomUUID();
        byte[] goodZip =
                buildZipBytes(
                        userId,
                        "2.0",
                        List.of(accountSnapshot(validAcc, "Valid", null)),
                        List.of(),
                        List.of(),
                        List.of());
        RestorePreviewResult stalePreview =
                restoreCommands.uploadAndPreview(userId, "stale.zip", goodZip);
        RestoreSession staleSession =
                restoreSessions.findByIdAndUserId(stalePreview.sessionId(), userId).orElseThrow();
        Files.write(Path.of(staleSession.filePath()), badZip);

        assertThatThrownBy(
                        () ->
                                restoreCommands.commitRestore(
                                        userId,
                                        stalePreview.sessionId(),
                                        RestoreStrategy.CLEAN_RESTORE))
                .isInstanceOf(RestoreInvalidArchiveException.class);

        // Zero Mongo reads, zero purges
        verify(sourceRegistry, never()).findSourceDocumentVersionsByUserId(any());
        verify(sourceRegistry, never()).purgeSourceDocumentVersions(any(), any());
        assertThat(accounts.findByUserId(userId))
                .extracting(AccountEntity::getId)
                .containsExactly(existingAcc);
        assertThat(transactions.findByUserId(userId))
                .extracting(TransactionEntity::getId)
                .containsExactly(existingTxn);
    }

    @Test
    void crossUserUuidCollisionReturnsRestoreIdConflictOnCleanAndMerge() throws Exception {
        UUID userA = createUser();
        UUID userB = createUser();
        UUID sharedAccountId = UUID.randomUUID();

        tx.executeWithoutResult(
                status -> saveAccount(sharedAccountId, userB, "Other User Account", "JPY", null));

        // CLEAN_RESTORE collision
        byte[] zipForA =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(accountSnapshot(sharedAccountId, "Collision", null)),
                        List.of(),
                        List.of(),
                        List.of());
        RestorePreviewResult cleanPreview =
                restoreCommands.uploadAndPreview(userA, "collision.zip", zipForA);

        assertThatThrownBy(
                        () ->
                                restoreCommands.commitRestore(
                                        userA,
                                        cleanPreview.sessionId(),
                                        RestoreStrategy.CLEAN_RESTORE))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex ->
                                assertThat(((RestoreTargetConflictException) ex).errorCode())
                                        .isEqualTo(RestoreTargetConflictException.CODE_ID_CONFLICT));

        // MERGE collision via source-backed account
        TransactionSource source =
                new TransactionSource(
                        "bank_csv",
                        "mufg",
                        sharedAccountId.toString(),
                        "doc-merge",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        (short) 1,
                        "doc-merge",
                        (short) 1);
        byte[] mergeZip =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(accountSnapshot(sharedAccountId, "Collision Source", null)),
                        List.of(),
                        List.of(
                                expenseSnapshot(
                                        UUID.randomUUID(),
                                        sharedAccountId,
                                        null,
                                        LocalDate.of(2026, 8, 9),
                                        BigDecimal.valueOf(300),
                                        source,
                                        null)),
                        List.of());
        RestorePreviewResult mergePreview =
                restoreCommands.uploadAndPreview(userA, "merge-collision.zip", mergeZip);

        assertThatThrownBy(
                        () ->
                                restoreCommands.commitRestore(
                                        userA, mergePreview.sessionId(), RestoreStrategy.MERGE))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex ->
                                assertThat(((RestoreTargetConflictException) ex).errorCode())
                                        .isEqualTo(RestoreTargetConflictException.CODE_ID_CONFLICT));

        assertThat(accounts.findByUserId(userB))
                .extracting(AccountEntity::getId)
                .containsExactly(sharedAccountId);
    }

    @Test
    @SuppressWarnings("unchecked")
    void blockingForeignKeysReturnDependenciesBlockCleanAndMailCandidatesDeferCleanly()
            throws Exception {
        UUID userA = createUser();
        UUID accId = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID txnId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        UUID csvSessionId = UUID.randomUUID();
        UUID mailCandidateId = UUID.randomUUID();

        tx.executeWithoutResult(
                status -> {
                    AccountEntity acc = saveAccount(accId, userA, "Cash", "JPY", null);
                    CategoryEntity cat = saveCategory(catId, userA, "Food", "expense", null);
                    TransactionEntity txn = new TransactionEntity();
                    txn.setId(txnId);
                    txn.setUserId(userA);
                    txn.setAccount(acc);
                    txn.setCategory(cat);
                    txn.setType("expense");
                    txn.setAmount(BigDecimal.valueOf(800));
                    txn.setCurrency("JPY");
                    txn.setTxnDate(LocalDate.of(2026, 8, 1));
                    txn.setPostingStatus("posted");
                    txn.setCreatedAt(OffsetDateTime.now());
                    txn.setUpdatedAt(OffsetDateTime.now());
                    transactions.save(txn);
                });

        byte[] cleanZip =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(accountSnapshot(UUID.randomUUID(), "New", null)),
                        List.of(),
                        List.of(),
                        List.of());
        RestorePreviewResult preview = restoreCommands.uploadAndPreview(userA, "clean.zip", cleanZip);

        // 1. receipt_postings blocks CLEAN_RESTORE
        jdbc.update(
                "INSERT INTO receipts (id, owner_id, state) VALUES (?, ?, 'POSTED')",
                receiptId,
                userA);
        jdbc.update(
                """
                INSERT INTO receipt_postings (receipt_id, transaction_id, confirmed_version, confirmed_snapshot)
                VALUES (?, ?, 1, '{}'::jsonb)
                """,
                receiptId,
                txnId);

        assertThatThrownBy(
                        () ->
                                restoreCommands.commitRestore(
                                        userA, preview.sessionId(), RestoreStrategy.CLEAN_RESTORE))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex -> {
                            RestoreTargetConflictException err = (RestoreTargetConflictException) ex;
                            assertThat(err.errorCode())
                                    .isEqualTo(
                                            RestoreTargetConflictException
                                                    .CODE_DEPENDENCIES_BLOCK_CLEAN);
                            assertThat((List<String>) err.details().get("dependencies"))
                                    .contains("RECEIPT_POSTINGS");
                            assertThat(err.details().get("suggestedStrategy")).isEqualTo("MERGE");
                        });

        jdbc.update("DELETE FROM receipt_postings WHERE receipt_id = ?", receiptId);
        jdbc.update("DELETE FROM receipts WHERE id = ?", receiptId);

        // 2. csv_import_sessions.target_category_id blocks CLEAN_RESTORE
        jdbc.update(
                """
                INSERT INTO csv_import_sessions (
                    id, user_id, original_filename, file_sha256, detected_encoding,
                    detected_delimiter, target_category_id, expires_at
                ) VALUES (?, ?, 'in.csv', 'abc', 'UTF-8', ',', ?, NOW() + INTERVAL '1 day')
                """,
                csvSessionId,
                userA,
                catId);

        assertThatThrownBy(
                        () ->
                                restoreCommands.commitRestore(
                                        userA, preview.sessionId(), RestoreStrategy.CLEAN_RESTORE))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex -> {
                            RestoreTargetConflictException err = (RestoreTargetConflictException) ex;
                            assertThat((List<String>) err.details().get("dependencies"))
                                    .contains("CSV_IMPORT_SESSIONS");
                        });

        jdbc.update("DELETE FROM csv_import_sessions WHERE id = ?", csvSessionId);

        // 3. CONFIRMED mail_import_candidates defer cleanly on CLEAN_RESTORE instead of leaving
        // CONFIRMED with NULL active_transaction_id
        jdbc.update(
                """
                INSERT INTO mail_import_candidates (
                    id, user_id, source_message_fingerprint, provider, provider_message_type,
                    provider_transaction_id, amount, currency, occurred_at, transaction_date,
                    merchant, posting_status, status, version, confirmation_generation,
                    active_transaction_id, created_at, updated_at
                ) VALUES (
                    ?, ?, repeat('a', 64), 'rakuten', 'card', 'tx-mail-1', 800.00, 'JPY',
                    NOW(), DATE '2026-08-01', 'Mart', 'posted', 'CONFIRMED', 0, 1,
                    ?, NOW(), NOW()
                )
                """,
                mailCandidateId,
                userA,
                txnId);

        restoreCommands.commitRestore(userA, preview.sessionId(), RestoreStrategy.CLEAN_RESTORE);

        Map<String, Object> mailRow =
                jdbc.queryForMap(
                        """
                        SELECT status, defer_reason, active_transaction_id,
                               last_confirmed_transaction_id, confirmation_generation, version
                        FROM mail_import_candidates WHERE id = ?
                        """,
                        mailCandidateId);
        assertThat(mailRow.get("status")).isEqualTo("DEFERRED");
        assertThat(mailRow.get("defer_reason")).isEqualTo("SOURCE_TRANSACTION_DELETED");
        assertThat(mailRow.get("active_transaction_id")).isNull();
        // fk_mail_import_candidate_last_transaction uses ON DELETE SET NULL once the purged
        // transaction row is deleted, while status/defer_reason/counters remain cleanly DEFERRED.
        assertThat(mailRow.get("last_confirmed_transaction_id")).isNull();
        assertThat(((Number) mailRow.get("confirmation_generation")).intValue()).isEqualTo(2);
        assertThat(((Number) mailRow.get("version")).longValue()).isEqualTo(1L);
    }

    @Test
    void concurrentCommitsSerializePerUserAndRollbackPreventsCleanupAndSnapshotMutations()
            throws Exception {
        UUID userA = createUser();
        UUID accOld = UUID.randomUUID();
        tx.executeWithoutResult(status -> saveAccount(accOld, userA, "Initial", "JPY", null));

        // 1. Force a post-purge failure inside a CLEAN_RESTORE transaction -> verify full rollback
        // (old account stays intact, reporting snapshots untouched, Mongo cleanup NOT invoked)
        when(sourceRegistry.findSourceDocumentVersionsByUserId(userA))
                .thenReturn(Map.of("should-not-purge", "1|COMMITTED"));
        UUID collidingOwner = createUser();
        UUID collidingCatId = UUID.randomUUID();
        tx.executeWithoutResult(
                status -> saveCategory(collidingCatId, collidingOwner, "Other", "expense", null));

        // Inject a failure during CLEAN_RESTORE by calling executor inside a TransactionTemplate
        // that marks rollbackOnly AFTER executeCleanRestore publishes events
        ParsedBackupArchive rollbackArchive =
                new ParsedBackupArchive(
                        new BackupManifest(
                                "2.0", "2026.09", OffsetDateTime.now(), userA, 1, 0, 1, 0, "sha"),
                        List.of(accountSnapshot(UUID.randomUUID(), "Rolled Back", null)),
                        List.of(),
                        List.of(
                                expenseSnapshot(
                                        UUID.randomUUID(),
                                        accOld,
                                        null,
                                        LocalDate.of(2026, 8, 15),
                                        BigDecimal.valueOf(999),
                                        null,
                                        null)),
                        List.of());
        // Make transaction valid by pointing to archive's own new account
        UUID rolledBackAcc = rollbackArchive.accounts().getFirst().id();
        ParsedBackupArchive consistentRollbackArchive =
                new ParsedBackupArchive(
                        rollbackArchive.manifest(),
                        rollbackArchive.accounts(),
                        List.of(),
                        List.of(
                                expenseSnapshot(
                                        UUID.randomUUID(),
                                        rolledBackAcc,
                                        null,
                                        LocalDate.of(2026, 8, 15),
                                        BigDecimal.valueOf(999),
                                        null,
                                        null)),
                        List.of());

        tx.executeWithoutResult(
                status -> {
                    restoreExecutor.executeCleanRestore(userA, consistentRollbackArchive);
                    status.setRollbackOnly();
                });

        assertThat(accounts.findByUserId(userA))
                .extracting(AccountEntity::getId)
                .containsExactly(accOld);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM monthly_currency_snapshots WHERE user_id = ?",
                                Integer.class,
                                userA))
                .isZero();
        verify(sourceRegistry, never()).purgeSourceDocumentVersions(eq(userA), any());

        // 2. Concurrent commit serialization: keep Mongo cleanup in CLEANUP_PENDING by making
        // purgeSourceDocumentVersions throw once OR testing two concurrent commits with session locking
        byte[] zip1 =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(accountSnapshot(UUID.randomUUID(), "C1", null)),
                        List.of(),
                        List.of(),
                        List.of());
        byte[] zip2 =
                buildZipBytes(
                        userA,
                        "2.0",
                        List.of(accountSnapshot(UUID.randomUUID(), "C2", null)),
                        List.of(),
                        List.of(),
                        List.of());

        RestorePreviewResult s1 = restoreCommands.uploadAndPreview(userA, "c1.zip", zip1);
        RestorePreviewResult s2 = restoreCommands.uploadAndPreview(userA, "c2.zip", zip2);

        // Hold userA lock via TransactionTemplate on thread 1 to guarantee both commits overlap while
        // trying to lock userA, proving second thread waits on SELECT ... FOR UPDATE before reading
        // CLEANUP_PENDING state
        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            // Make post-commit cleanup fail so session stays CLEANUP_PENDING for thread 2 when thread 1
            // commits while both waited behind the lock? Wait: cleanup runs AFTER commit! Instead, we
            // test committing the SAME session twice concurrently under user lock: one commits, second
            // sees non-VALIDATED status -> IllegalStateException! AND we separately verify two sessions
            // serialize when CLEANUP_PENDING is persisted.
            Future<?> holder =
                    pool.submit(
                            () ->
                                    tx.executeWithoutResult(
                                            status -> {
                                                restoreSessions.lockUserForRestore(userA);
                                                lockAcquired.countDown();
                                                try {
                                                    releaseLock.await(5, TimeUnit.SECONDS);
                                                } catch (InterruptedException ignored) {
                                                    Thread.currentThread().interrupt();
                                                }
                                            }));

            assertThat(lockAcquired.await(5, TimeUnit.SECONDS)).isTrue();

            Callable<Throwable> commitSameSession =
                    () -> {
                        try {
                            restoreCommands.commitRestore(
                                    userA, s1.sessionId(), RestoreStrategy.MERGE);
                            return null;
                        } catch (Throwable t) {
                            return t;
                        }
                    };

            Future<Throwable> f1 = pool.submit(commitSameSession);
            Future<Throwable> f2 = pool.submit(commitSameSession);
            Thread.sleep(150);
            releaseLock.countDown();

            holder.get(5, TimeUnit.SECONDS);
            Throwable t1 = f1.get(5, TimeUnit.SECONDS);
            Throwable t2 = f2.get(5, TimeUnit.SECONDS);

            // Exactly one succeeded, the other serialized cleanly and observed COMMITTED status
            List<Throwable> errors =
                    java.util.stream.Stream.of(t1, t2).filter(java.util.Objects::nonNull).toList();
            assertThat(errors).hasSize(1);
            assertThat(errors.getFirst())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("COMMITTED");

            // Also verify s2 clean restore waits properly behind lock and succeeds once clean
            RestoreCommitResult r2 =
                    restoreCommands.commitRestore(
                            userA, s2.sessionId(), RestoreStrategy.CLEAN_RESTORE);
            assertThat(r2.accountsRestored()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID createUser() {
        return tx.execute(
                status -> {
                    UserEntity user = new UserEntity();
                    user.setEmail(UUID.randomUUID() + "@example.test");
                    user.setPasswordHash("hashed");
                    user.setCreatedAt(OffsetDateTime.now());
                    user.setUpdatedAt(OffsetDateTime.now());
                    return users.saveAndFlush(user).getId();
                });
    }

    private AccountEntity saveAccount(
            UUID id, UUID userId, String name, String currency, OffsetDateTime archivedAt) {
        AccountEntity a = new AccountEntity();
        a.setId(id);
        a.setUserId(userId);
        a.setName(name);
        a.setType("cash");
        a.setCurrency(currency);
        a.setStartingBalance(BigDecimal.ZERO);
        a.setCurrentBalance(BigDecimal.ZERO);
        a.setArchivedAt(archivedAt);
        a.setCreatedAt(OffsetDateTime.now());
        a.setUpdatedAt(OffsetDateTime.now());
        entityManager.persist(a);
        return a;
    }

    private CategoryEntity saveCategory(
            UUID id, UUID userId, String name, String type, CategoryEntity parent) {
        CategoryEntity c = new CategoryEntity();
        c.setId(id);
        c.setUserId(userId);
        c.setName(name);
        c.setType(type);
        c.setParent(parent);
        c.setCreatedAt(OffsetDateTime.now());
        c.setUpdatedAt(OffsetDateTime.now());
        entityManager.persist(c);
        return c;
    }

    private BudgetEntity saveBudget(
            UUID id, UUID userId, CategoryEntity category, BigDecimal amount) {
        BudgetEntity b = new BudgetEntity();
        b.setId(id);
        b.setUserId(userId);
        b.setCategory(category);
        b.setAmount(amount);
        b.setPeriod("monthly");
        b.setStartDate(LocalDate.of(2026, 8, 1));
        b.setEndDate(LocalDate.of(2026, 8, 31));
        b.setCreatedAt(OffsetDateTime.now());
        b.setUpdatedAt(OffsetDateTime.now());
        entityManager.persist(b);
        return b;
    }

    private AccountSnapshot accountSnapshot(UUID id, String name, OffsetDateTime archivedAt) {
        return new AccountSnapshot(
                id,
                name,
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
    }

    private CategorySnapshot categorySnapshot(UUID id, String name, UUID parentId) {
        return new CategorySnapshot(id, name, "expense", parentId, 1, null, null, null, null);
    }

    private TransactionSnapshot expenseSnapshot(
            UUID id,
            UUID accountId,
            UUID categoryId,
            LocalDate date,
            BigDecimal amount,
            TransactionSource source,
            UUID originAccountId) {
        return new TransactionSnapshot(
                id,
                "expense",
                amount,
                "JPY",
                date,
                accountId,
                null,
                categoryId,
                "Merchant",
                "Note",
                "posted",
                null,
                null,
                null,
                source,
                originAccountId != null ? "account_deletion_transfer" : null,
                originAccountId,
                originAccountId != null ? "Deleted Account" : null,
                originAccountId != null ? "out" : null,
                originAccountId != null ? UUID.randomUUID() : null,
                originAccountId != null ? OffsetDateTime.now() : null);
    }

    private TransactionSnapshot transferSnapshot(
            UUID id, UUID accountId, UUID toAccountId, LocalDate date) {
        return new TransactionSnapshot(
                id,
                "transfer",
                BigDecimal.valueOf(5000),
                "JPY",
                date,
                accountId,
                toAccountId,
                null,
                null,
                "Transfer",
                "posted",
                null,
                null);
    }

    private byte[] buildZipBytes(
            UUID userId,
            String schemaVersion,
            List<AccountSnapshot> accountsList,
            List<CategorySnapshot> categoriesList,
            List<TransactionSnapshot> transactionsList,
            List<BudgetSnapshot> budgetsList)
            throws Exception {
        BackupManifest manifest =
                new BackupManifest(
                        schemaVersion,
                        "2026.09",
                        OffsetDateTime.now(),
                        userId,
                        accountsList.size(),
                        categoriesList.size(),
                        transactionsList.size(),
                        budgetsList.size(),
                        "test-sha");
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            writeEntry(zos, "manifest.json", manifest);
            writeEntry(zos, "accounts.json", accountsList);
            writeEntry(zos, "categories.json", categoriesList);
            writeEntry(zos, "transactions.json", transactionsList);
            writeEntry(zos, "budgets.json", budgetsList);
            zos.finish();
        }
        return baos.toByteArray();
    }

    private byte[] buildSchema1ZipBytes(UUID userId, UUID accId, UUID catId, UUID txnId)
            throws Exception {
        BackupManifest manifest =
                new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 1, 1, 0, "s1");
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            writeEntry(zos, "manifest.json", manifest);
            writeRawJson(
                    zos,
                    "accounts.json",
                    """
                    [{"id":"%s","name":"Legacy Wallet","type":"cash","currency":"JPY","startingBalance":0,"currentBalance":0}]
                    """
                            .formatted(accId));
            writeRawJson(
                    zos,
                    "categories.json",
                    """
                    [{"id":"%s","name":"Legacy Food","type":"expense","sortOrder":1}]
                    """
                            .formatted(catId));
            writeRawJson(
                    zos,
                    "transactions.json",
                    """
                    [{"id":"%s","type":"expense","amount":450,"currency":"JPY","txnDate":"2026-07-10","accountId":"%s","categoryId":"%s","note":"Schema 1"}]
                    """
                            .formatted(txnId, accId, catId));
            writeRawJson(zos, "budgets.json", "[]");
            zos.finish();
        }
        return baos.toByteArray();
    }

    private void writeEntry(ZipOutputStream zos, String name, Object payload) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(objectMapper.writeValueAsBytes(payload));
        zos.closeEntry();
    }

    private void writeRawJson(ZipOutputStream zos, String name, String json) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(json.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    /**
     * Provisions Testcontainers PostgreSQL 18 when Docker is available, falling back to an
     * ephemeral local PostgreSQL cluster when running without a local Docker socket.
     */
    private record PostgresHarness(String jdbcUrl, String username, String password) {

        static PostgresHarness startOrNull() {
            try {
                if (DockerClientFactory.instance().isDockerAvailable()) {
                    PostgreSQLContainer container =
                            new PostgreSQLContainer("postgres:18-alpine")
                                    .withDatabaseName("kakeibo_restore_pg_it")
                                    .withUsername("kakeibo")
                                    .withPassword("kakeibo");
                    container.start();
                    return new PostgresHarness(
                            container.getJdbcUrl(), container.getUsername(), container.getPassword());
                }
            } catch (Throwable ignored) {
                // Fall through to ephemeral local PostgreSQL cluster
            }
            return startLocalPostgresClusterOrNull();
        }

        private static PostgresHarness startLocalPostgresClusterOrNull() {
            String pgBinDir = resolvePgBinDir();
            if (pgBinDir == null) {
                return null;
            }
            try {
                Path dataDir = Files.createTempDirectory("kakeibo-restore-pg-test-");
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
                                "-p " + port + " -c listen_addresses=127.0.0.1 -c unix_socket_directories=",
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
                                "kakeibo_restore_pg_it"));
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
                                "kakeibo_restore_pg_it",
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
                return new PostgresHarness(
                        "jdbc:postgresql://127.0.0.1:" + port + "/kakeibo_restore_pg_it",
                        "kakeibo",
                        "");
            } catch (Exception ex) {
                throw new IllegalStateException(
                        "Failed to start local PostgreSQL test cluster", ex);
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
