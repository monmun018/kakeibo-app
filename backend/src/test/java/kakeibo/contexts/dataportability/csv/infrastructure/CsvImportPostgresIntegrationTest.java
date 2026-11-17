package kakeibo.contexts.dataportability.csv.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.io.InputStream;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.CommitResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.UploadPreviewResult;
import kakeibo.contexts.dataportability.csv.application.CsvImportQueryService;
import kakeibo.contexts.dataportability.csv.application.CsvPresetRegistry;
import kakeibo.contexts.dataportability.csv.application.CsvSessionReuploadRequiredException;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import kakeibo.contexts.dataportability.csv.infrastructure.persistence.JpaCsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.KakeiboExportCsvAdapter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.PayPayCsvAdapter;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountCommandService.CreateAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountDeletionFactsProvider;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountDeletionOperationRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountUsage;
import kakeibo.contexts.ledger.category.application.CategoryCommandService;
import kakeibo.contexts.ledger.category.application.CategoryCommandService.CreateCategoryCommand;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.infrastructure.messaging.OutboxTransactionEvents;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaImportedTransactionDuplicateChecker;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionCategoryUsage;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionCommandLog;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionWriteFactRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataRepository;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.contexts.reporting.infrastructure.integration.MonthlySnapshotRebuildConsumer;
import kakeibo.contexts.reporting.infrastructure.persistence.JpaMonthlySnapshotRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-end PostgreSQL + Flyway integration tests covering PayPay and Kakeibo Export CSV
 * imports, provenance persistence, cross-language deduplication, concurrent user commit locking,
 * rollback behavior, and legacy session backward compatibility.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    CsvDocumentReader.class,
    PayPayCsvAdapter.class,
    KakeiboExportCsvAdapter.class,
    CsvPresetRegistry.class,
    ErrorReportCsvWriter.class,
    JpaCsvImportSessionRepository.class,
    ExportFileStorage.class,
    CsvImportCommandService.class,
    CsvImportQueryService.class,
    JpaAccountRepository.class,
    JpaAccountUsage.class,
    JpaAccountBalanceUpdater.class,
    JpaAccountSourceCleanupRepository.class,
    JpaAccountDeletionFactsProvider.class,
    JpaAccountDeletionOperationRepository.class,
    AccountQueryService.class,
    AccountCommandService.class,
    JpaCategoryRepository.class,
    CategoryQueryService.class,
    CategoryCommandService.class,
    JpaTransactionCategoryUsage.class,
    JpaTransactionWriteFactRepository.class,
    JpaTransactionRepository.class,
    JpaTransactionQueryRepository.class,
    JpaTransactionCommandLog.class,
    JpaTransactionSourceRepository.class,
    JpaImportedTransactionDuplicateChecker.class,
    OutboxTransactionEvents.class,
    TransactionCommandService.class,
    JpaMonthlySnapshotRepository.class,
    MonthlySnapshotCommandService.class,
    MonthlySnapshotRebuildConsumer.class,
    CsvImportPostgresIntegrationTest.TestConfig.class
})
class CsvImportPostgresIntegrationTest {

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
            tempExportDir = Files.createTempDirectory("kakeibo-csv-pg-it-");
        }
        registry.add("spring.datasource.url", POSTGRES::jdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::username);
        registry.add("spring.datasource.password", POSTGRES::password);
        registry.add("kakeibo.export.storage-dir", () -> tempExportDir.toString());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        UuidGenerator uuidGenerator() {
            return new UuidGenerator();
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-10-20T00:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        kakeibo.contexts.identity.user.application.IdentityUserDirectory identityUserDirectory(
                UserJpaRepository users) {
            return userId ->
                    users.findById(userId)
                            .map(
                                    u ->
                                            new kakeibo.contexts.identity.user.application.IdentityUserDirectory
                                                    .IdentityUserView(u.getId(), u.getBaseCurrency()));
        }

        @Bean
        kakeibo.contexts.imports.application.port.BankSourceRegistry bankSourceRegistry() {
            return mock(kakeibo.contexts.imports.application.port.BankSourceRegistry.class);
        }
    }

    @Autowired private UserJpaRepository users;
    @Autowired private AccountJpaRepository accountJpaRepository;
    @Autowired private TransactionJpaRepository transactions;
    @Autowired private TransactionSourceMetadataRepository sourceMetadata;
    @Autowired private CsvImportCommandService commandService;
    @Autowired private CsvImportQueryService queryService;
    @Autowired private AccountCommandService accountCommands;
    @Autowired private AccountQueryService accountQueries;
    @Autowired private CategoryCommandService categoryCommands;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void payPayCommitDeduplicatesCrossLanguageIsolatesUsersAndSkipsAutoCreateForDuplicates()
            throws Exception {
        UUID userA = createUser();
        UUID userB = createUser();

        AccountResult userAWallet =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userA,
                                "PayPay Main",
                                AccountType.EWALLET,
                                Currency.JPY,
                                "wallet",
                                "#ef4444",
                                BigDecimal.ZERO,
                                AccountProvider.PAYPAY));
        AccountResult userBWallet =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userB,
                                "User B PayPay",
                                AccountType.EWALLET,
                                Currency.JPY,
                                "wallet",
                                "#ef4444",
                                BigDecimal.ZERO,
                                AccountProvider.PAYPAY));

        byte[] jpBytes = loadFixtureBytes("/fixtures/csv/paypay_synthetic_jp.csv");
        byte[] enBytes = loadFixtureBytes("/fixtures/csv/paypay_synthetic_en.csv");

        // 1. User A imports JP synthetic fixture (14 rows: 9 candidate, 5 filtered under default)
        UploadPreviewResult jpUpload =
                commandService.uploadAndPreview(userA, "jp.csv", jpBytes, null);
        assertThat(jpUpload.presetId()).isEqualTo("PAYPAY");

        commandService.configureSession(
                userA,
                jpUpload.sessionId(),
                Map.of("accountMode", "SINGLE_ACCOUNT", "includePointTransactions", false),
                UnmatchedFieldStrategy.STRICT,
                userAWallet.id());
        CommitResult jpCommit = commandService.commitImport(userA, jpUpload.sessionId());
        assertThat(jpCommit.importedCount()).isEqualTo(9);
        assertThat(jpCommit.filteredCount()).isEqualTo(5);
        assertThat(jpCommit.duplicateCount()).isEqualTo(0);
        assertThat(jpCommit.errorCount()).isEqualTo(0);
        assertThat(jpCommit.errorReportAvailable()).isFalse();

        // Verify provenance persisted with importSessionId = null and provider = paypay
        List<TransactionEntity> userATxns = transactions.findByUserId(userA);
        assertThat(userATxns).hasSize(9);
        List<TransactionSourceMetadataEntity> sources =
                sourceMetadata.findByTransactionIdIn(
                        userATxns.stream().map(TransactionEntity::getId).toList());
        assertThat(sources).hasSize(9);
        assertThat(sources)
                .allSatisfy(
                        s -> {
                            assertThat(s.getProvider()).isEqualTo("paypay");
                            assertThat(s.getSourceType()).isEqualTo("csv_import");
                            assertThat(s.getImportSessionId()).isNull();
                            assertThat(s.getDedupeKey()).startsWith("paypay-csv:v1:");
                        });

        // 2. User A imports EN synthetic fixture in BY_METHOD + AUTO_CREATE:
        //    9 rows: 4 filtered (Top-Up + 3 point rows), 2 shared with JP (duplicate!), 3 new (SYNTH_EN_0002, 0005, 0006)
        //    Notice: SYNTH_EN_0004 (Top-Up on Credit VISA 9999) is filtered and SYNTH_SHARED_01 (Credit VISA 8888) is duplicate,
        //    so NEITHER Credit card account may be auto-created!
        UploadPreviewResult enUpload =
                commandService.uploadAndPreview(userA, "en.csv", enBytes, "PAYPAY");
        commandService.configureSession(
                userA,
                enUpload.sessionId(),
                Map.of(
                        "accountMode",
                        "BY_METHOD",
                        "includePointTransactions",
                        false,
                        "methodAccountIds",
                        Map.of("COMBINED:PAYPAY_BALANCE+PAYPAY_POINT", userAWallet.id().toString())),
                UnmatchedFieldStrategy.AUTO_CREATE,
                null);
        CommitResult enCommit = commandService.commitImport(userA, enUpload.sessionId());
        assertThat(enCommit.importedCount()).isEqualTo(3);
        assertThat(enCommit.filteredCount()).isEqualTo(4);
        assertThat(enCommit.duplicateCount()).isEqualTo(2);
        assertThat(enCommit.errorCount()).isEqualTo(0);

        List<AccountResult> userAAccounts = accountQueries.listByUser(new ListAccountsQuery(userA));
        assertThat(userAAccounts)
                .extracting(AccountResult::name)
                .containsExactlyInAnyOrder("PayPay Main", "PayPay Balance");
        assertThat(userAAccounts)
                .extracting(AccountResult::name)
                .doesNotContain("Credit VISA 8888", "Credit VISA 9999");

        // 3. Re-enabling includePointTransactions on EN file imports only the 3 point rows now
        UploadPreviewResult enPointsUpload =
                commandService.uploadAndPreview(userA, "en-points.csv", enBytes, "PAYPAY");
        commandService.configureSession(
                userA,
                enPointsUpload.sessionId(),
                Map.of(
                        "accountMode",
                        "BY_METHOD",
                        "includePointTransactions",
                        true,
                        "methodAccountIds",
                        Map.of("COMBINED:PAYPAY_BALANCE+PAYPAY_POINT", userAWallet.id().toString())),
                UnmatchedFieldStrategy.AUTO_CREATE,
                null);
        CommitResult enPointsCommit = commandService.commitImport(userA, enPointsUpload.sessionId());
        assertThat(enPointsCommit.importedCount()).isEqualTo(3);
        assertThat(enPointsCommit.filteredCount()).isEqualTo(1);
        assertThat(enPointsCommit.duplicateCount()).isEqualTo(5);

        // 4. User B importing the same JP file is completely isolated from User A's dedupe keys
        UploadPreviewResult userBUpload =
                commandService.uploadAndPreview(userB, "jp-user-b.csv", jpBytes, null);
        commandService.configureSession(
                userB,
                userBUpload.sessionId(),
                Map.of("accountMode", "SINGLE_ACCOUNT", "includePointTransactions", false),
                UnmatchedFieldStrategy.STRICT,
                userBWallet.id());
        CommitResult userBCommit = commandService.commitImport(userB, userBUpload.sessionId());
        assertThat(userBCommit.importedCount()).isEqualTo(9);
        assertThat(userBCommit.duplicateCount()).isEqualTo(0);
    }

    @Test
    void concurrentPayPayCommitsForSameUserAreSerializedWithoutDuplicateWrites() throws Exception {
        UUID userId = createUser();
        AccountResult acc1 =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userId,
                                "Wallet One",
                                AccountType.EWALLET,
                                Currency.JPY,
                                "wallet",
                                "#ef4444",
                                BigDecimal.ZERO,
                                AccountProvider.PAYPAY));
        AccountResult acc2 =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userId,
                                "Wallet Two",
                                AccountType.EWALLET,
                                Currency.JPY,
                                "wallet",
                                "#0ea5e9",
                                BigDecimal.ZERO,
                                AccountProvider.PAYPAY));

        byte[] jpBytes = loadFixtureBytes("/fixtures/csv/paypay_synthetic_jp.csv");
        UploadPreviewResult s1 = commandService.uploadAndPreview(userId, "c1.csv", jpBytes, null);
        UploadPreviewResult s2 = commandService.uploadAndPreview(userId, "c2.csv", jpBytes, null);

        commandService.configureSession(
                userId,
                s1.sessionId(),
                Map.of("accountMode", "SINGLE_ACCOUNT", "includePointTransactions", false),
                UnmatchedFieldStrategy.STRICT,
                acc1.id());
        commandService.configureSession(
                userId,
                s2.sessionId(),
                Map.of("accountMode", "SINGLE_ACCOUNT", "includePointTransactions", false),
                UnmatchedFieldStrategy.STRICT,
                acc2.id());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<CommitResult> t1 =
                    () -> {
                        ready.countDown();
                        go.await(5, TimeUnit.SECONDS);
                        return commandService.commitImport(userId, s1.sessionId());
                    };
            Callable<CommitResult> t2 =
                    () -> {
                        ready.countDown();
                        go.await(5, TimeUnit.SECONDS);
                        return commandService.commitImport(userId, s2.sessionId());
                    };
            Future<CommitResult> f1 = pool.submit(t1);
            Future<CommitResult> f2 = pool.submit(t2);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            CommitResult r1 = f1.get(15, TimeUnit.SECONDS);
            CommitResult r2 = f2.get(15, TimeUnit.SECONDS);
            assertThat(r1.importedCount() + r2.importedCount()).isEqualTo(9);
            assertThat(r1.duplicateCount() + r2.duplicateCount()).isEqualTo(9);
            assertThat(transactions.findByUserId(userId)).hasSize(9);
        }
    }

    @Test
    void rollsBackAutoCreatedAccountsWhenLedgerWriteFailsMidCommit() {
        UUID userId = createUser();
        String csv =
                "Date & Time,Amount Outgoing (Yen),Amount Incoming (Yen),Transaction Type,Business Name,Method,Transaction ID\n"
                        + "2026/10/01 09:00:00,500,-,Payment,Shop A,PayPay Balance,RB_TX_1\n"
                        + "2026/10/01 09:05:00,999,-,Payment,Shop B,PayPay Balance,RB_TX_2\n";
        UploadPreviewResult upload =
                commandService.uploadAndPreview(
                        userId, "rollback.csv", csv.getBytes(StandardCharsets.UTF_8), "PAYPAY");

        commandService.configureSession(
                userId,
                upload.sessionId(),
                Map.of("accountMode", "BY_METHOD", "includePointTransactions", false),
                UnmatchedFieldStrategy.AUTO_CREATE,
                null);

        jdbc.execute(
                """
                CREATE OR REPLACE FUNCTION fail_on_999_txn() RETURNS trigger AS $$
                BEGIN
                    IF NEW.amount = 999 THEN
                        RAISE EXCEPTION 'Simulated mid-commit ledger failure';
                    END IF;
                    RETURN NEW;
                END;
                $$ LANGUAGE plpgsql;
                CREATE TRIGGER trg_fail_on_999_txn
                    BEFORE INSERT ON transactions
                    FOR EACH ROW
                    EXECUTE FUNCTION fail_on_999_txn();
                """);
        try {
            assertThatThrownBy(() -> commandService.commitImport(userId, upload.sessionId()))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS trg_fail_on_999_txn ON transactions");
            jdbc.execute("DROP FUNCTION IF EXISTS fail_on_999_txn()");
        }

        // Auto-created PayPay Balance account, first transaction, and session COMMITTED state must all roll back
        assertThat(accountQueries.listByUser(new ListAccountsQuery(userId))).isEmpty();
        assertThat(transactions.findByUserId(userId)).isEmpty();
        CsvImportSession reloaded =
                queryService.getSession(userId, upload.sessionId()).orElseThrow();
        assertThat(reloaded.status().name()).isEqualTo("MAPPED");
    }

    @Test
    void commitsKakeiboExportAndPreservesLegacySessionReadAndReuploadContract() throws Exception {
        UUID userId = createUser();
        AccountResult jpyWallet =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userId,
                                "Cash JPY",
                                AccountType.CASH,
                                Currency.JPY,
                                "wallet",
                                "#ef4444",
                                BigDecimal.valueOf(50000),
                                null));
        AccountResult jpyBank =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userId,
                                "Bank JPY",
                                AccountType.BANK,
                                Currency.JPY,
                                "bank",
                                "#0ea5e9",
                                BigDecimal.valueOf(100000),
                                null));
        CategoryResult food =
                categoryCommands.create(
                        new CreateCategoryCommand(
                                userId, "Food", CategoryType.EXPENSE, null, 1, "food", "#f59e0b"));

        String exportCsv =
                "txn_date,type,amount,currency,account_name,to_account_name,category_name,counterparty,note,posting_status,origin_kind,origin_account_name,origin_transfer_direction,excluded_from_reporting\n"
                        + "2026-10-01,expense,1200,JPY,Cash JPY,,Food,Cafe Test,\"'=Formula\",posted,regular,,,false\n"
                        + "2026-10-02,transfer,5000,JPY,Bank JPY,Cash JPY,,,Topup cash,posted,regular,,,false\n"
                        + "2026-10-03,expense,800,JPY,Cash JPY,,Food,Mart,Pending row,pending,regular,,,false\n"
                        + "2026-10-04,transfer,900,JPY,Cash JPY,Bank JPY,,,Deletion,posted,account_deletion_transfer,Old,outgoing,true\n";

        UploadPreviewResult upload =
                commandService.uploadAndPreview(
                        userId, "export.csv", exportCsv.getBytes(StandardCharsets.UTF_8), null);
        assertThat(upload.presetId()).isEqualTo("KAKEIBO_EXPORT");

        commandService.configureSession(
                userId,
                upload.sessionId(),
                Map.of(
                        "accountMappings",
                        Map.of(
                                "Cash JPY",
                                jpyWallet.id().toString(),
                                "Bank JPY",
                                jpyBank.id().toString()),
                        "categoryMappings",
                        Map.of("Food", food.id().toString())),
                UnmatchedFieldStrategy.STRICT,
                null);
        CommitResult commit = commandService.commitImport(userId, upload.sessionId());
        assertThat(commit.importedCount()).isEqualTo(2);
        assertThat(commit.errorCount()).isEqualTo(2);
        assertThat(commit.errorReportAvailable()).isTrue();

        List<TransactionEntity> saved = transactions.findByUserId(userId);
        assertThat(saved).hasSize(2);
        assertThat(saved)
                .anySatisfy(
                        t -> {
                            if ("expense".equalsIgnoreCase(t.getType())) {
                                assertThat(t.getCounterpartyName()).isEqualTo("Cafe Test");
                                assertThat(t.getNote()).isEqualTo("'=Formula");
                            }
                        });

        // Legacy session compatibility: historical committed session remains readable, pending rejects with 409 code
        UUID legacyCommittedId = UUID.randomUUID();
        UUID legacyPendingId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO csv_import_sessions (
                    id, user_id, original_filename, file_sha256, detected_encoding, detected_delimiter,
                    column_mapping_json, preview_rows_json, total_rows, valid_rows, error_rows,
                    unmatched_strategy, status, committed_count, skipped_count, created_at, expires_at
                ) VALUES (?, ?, 'legacy_done.csv', 'sha', 'UTF-8', ',', '{}'::jsonb, '[]'::jsonb, 10, 10, 0,
                          'STRICT', 'COMMITTED', 10, 0, NOW(), NOW() + interval '1 day')
                """,
                legacyCommittedId,
                userId);
        jdbc.update(
                """
                INSERT INTO csv_import_sessions (
                    id, user_id, original_filename, file_sha256, detected_encoding, detected_delimiter,
                    column_mapping_json, preview_rows_json, total_rows,
                    unmatched_strategy, status, created_at, expires_at
                ) VALUES (?, ?, 'legacy_pending.csv', 'sha', 'UTF-8', ',', '{}'::jsonb, '[]'::jsonb, 5,
                          'STRICT', 'PREVIEWING', NOW(), NOW() + interval '1 day')
                """,
                legacyPendingId,
                userId);

        List<CsvImportSession> history = queryService.listHistory(userId, 10);
        assertThat(history)
                .extracting(CsvImportSession::id)
                .contains(legacyCommittedId, legacyPendingId, upload.sessionId());

        assertThatThrownBy(
                        () ->
                                commandService.configureSession(
                                        userId, legacyPendingId, Map.of(), UnmatchedFieldStrategy.STRICT, null))
                .isInstanceOf(CsvSessionReuploadRequiredException.class);
        assertThatThrownBy(() -> commandService.commitImport(userId, legacyPendingId))
                .isInstanceOf(CsvSessionReuploadRequiredException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void kakeiboExportMapsSameCategoryNameIndependentlyByTransactionType() {
        UUID userId = createUser();
        AccountResult cash =
                accountCommands.createAccount(
                        new CreateAccountCommand(
                                userId,
                                "Cash JPY",
                                AccountType.CASH,
                                Currency.JPY,
                                "wallet",
                                "#10b981",
                                BigDecimal.ZERO,
                                null));
        CategoryResult incomeOther =
                categoryCommands.create(
                        new CreateCategoryCommand(
                                userId,
                                "Other",
                                CategoryType.INCOME,
                                null,
                                1,
                                "income",
                                "#10b981"));
        CategoryResult expenseOther =
                categoryCommands.create(
                        new CreateCategoryCommand(
                                userId,
                                "Other",
                                CategoryType.EXPENSE,
                                null,
                                2,
                                "expense",
                                "#ef4444"));

        String exportCsv =
                "txn_date,type,amount,currency,account_name,to_account_name,category_name,counterparty,note,posting_status,origin_kind,origin_account_name,origin_transfer_direction,excluded_from_reporting\n"
                        + "2026-10-10,income,2000,JPY,Cash JPY,,Other,Client,Side income,posted,regular,,,false\n"
                        + "2026-10-11,expense,600,JPY,Cash JPY,,Other,Store,Misc spend,posted,regular,,,false\n";

        UploadPreviewResult upload =
                commandService.uploadAndPreview(
                        userId,
                        "same_cat_name.csv",
                        exportCsv.getBytes(StandardCharsets.UTF_8),
                        "KAKEIBO_EXPORT");
        Map<String, Object> kakeiboMeta =
                (Map<String, Object>) upload.presetMetadata().get("kakeiboExport");
        List<Map<String, Object>> categoryMeta =
                (List<Map<String, Object>>) kakeiboMeta.get("categories");
        assertThat(categoryMeta).hasSize(2);
        assertThat(categoryMeta)
                .anySatisfy(
                        item -> {
                            assertThat(item.get("mappingKey")).isEqualTo("income:Other");
                            assertThat(item.get("suggestedCategoryId")).isEqualTo(incomeOther.id());
                            assertThat(item.get("ambiguous")).isEqualTo(false);
                        })
                .anySatisfy(
                        item -> {
                            assertThat(item.get("mappingKey")).isEqualTo("expense:Other");
                            assertThat(item.get("suggestedCategoryId")).isEqualTo(expenseOther.id());
                            assertThat(item.get("ambiguous")).isEqualTo(false);
                        });

        // Verify both automatic (without explicit categoryMappings) and explicit (name, type) mapping work
        commandService.configureSession(
                userId,
                upload.sessionId(),
                Map.of(
                        "accountMappings",
                        Map.of("Cash JPY", cash.id().toString()),
                        "categoryMappings",
                        Map.of(
                                "income:Other",
                                incomeOther.id().toString(),
                                "expense:Other",
                                expenseOther.id().toString())),
                UnmatchedFieldStrategy.STRICT,
                null);
        CommitResult commit = commandService.commitImport(userId, upload.sessionId());
        assertThat(commit.importedCount()).isEqualTo(2);
        assertThat(commit.errorCount()).isEqualTo(0);

        List<TransactionEntity> saved = transactions.findByUserId(userId);
        assertThat(saved)
                .anySatisfy(
                        t -> {
                            assertThat(t.getType()).isEqualTo("income");
                            UUID catId =
                                    jdbc.queryForObject(
                                            "SELECT category_id FROM transactions WHERE id = ?",
                                            UUID.class,
                                            t.getId());
                            assertThat(catId).isEqualTo(incomeOther.id());
                        })
                .anySatisfy(
                        t -> {
                            assertThat(t.getType()).isEqualTo("expense");
                            UUID catId =
                                    jdbc.queryForObject(
                                            "SELECT category_id FROM transactions WHERE id = ?",
                                            UUID.class,
                                            t.getId());
                            assertThat(catId).isEqualTo(expenseOther.id());
                        });
    }

    private UUID createUser() {
        OffsetDateTime now = OffsetDateTime.now();
        UserEntity user = new UserEntity();
        user.setEmail("csv-it-" + UuidGenerator.nextUuid() + "@example.com");
        user.setPasswordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyha");
        user.setName("CSV IT User");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        return users.saveAndFlush(user).getId();
    }

    private byte[] loadFixtureBytes(String path) throws Exception {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            assertThat(is).isNotNull();
            return is.readAllBytes();
        }
    }

    private static final class PostgresHarness {

        private final PostgreSQLContainer container;
        private final Path localClusterDir;
        private final int port;
        private final String jdbcUrl;
        private final String username;
        private final String password;

        private PostgresHarness(
                PostgreSQLContainer container,
                Path localClusterDir,
                int port,
                String jdbcUrl,
                String username,
                String password) {
            this.container = container;
            this.localClusterDir = localClusterDir;
            this.port = port;
            this.jdbcUrl = jdbcUrl;
            this.username = username;
            this.password = password;
        }

        static PostgresHarness startOrNull() {
            String externalUrl = System.getenv("TEST_PG_URL");
            if (externalUrl != null && !externalUrl.isBlank()) {
                return new PostgresHarness(
                        null,
                        null,
                        0,
                        externalUrl,
                        System.getenv().getOrDefault("TEST_PG_USER", "kakeibo"),
                        System.getenv().getOrDefault("TEST_PG_PASSWORD", "kakeibo"));
            }
            if (isDockerAvailable()) {
                PostgreSQLContainer pg = new PostgreSQLContainer("postgres:18-alpine");
                pg.start();
                Runtime.getRuntime().addShutdownHook(new Thread(pg::stop));
                return new PostgresHarness(
                        pg, null, 0, pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
            }
            return startLocalPostgresOrNull();
        }

        String jdbcUrl() {
            return jdbcUrl;
        }

        String username() {
            return username;
        }

        String password() {
            return password;
        }

        private static boolean isDockerAvailable() {
            try {
                return DockerClientFactory.instance().isDockerAvailable();
            } catch (Throwable ex) {
                return false;
            }
        }

        private static PostgresHarness startLocalPostgresOrNull() {
            Path pgBin = resolveLocalPgBin();
            if (pgBin == null) {
                return null;
            }
            try {
                Path clusterDir = Files.createTempDirectory("kakeibo-csv-pgdata-");
                Path dataDir = clusterDir.resolve("data");
                Path pwFile = clusterDir.resolve("pw.txt");
                Files.writeString(pwFile, "kakeibo\n", StandardCharsets.UTF_8);

                runPg(
                        pgBin.resolve("initdb"),
                        "-D",
                        dataDir.toString(),
                        "-U",
                        "kakeibo",
                        "-A",
                        "scram-sha-256",
                        "--pwfile=" + pwFile,
                        "-E",
                        "UTF8",
                        "--locale=C");

                int port;
                try (ServerSocket socket = new ServerSocket(0)) {
                    port = socket.getLocalPort();
                }

                runPg(
                        pgBin.resolve("pg_ctl"),
                        "-D",
                        dataDir.toString(),
                        "-l",
                        clusterDir.resolve("postgres.log").toString(),
                        "-o",
                        "-p " + port + " -h 127.0.0.1 -k " + clusterDir,
                        "-w",
                        "start");

                runPg(
                        pgBin.resolve("createdb"),
                        "-h",
                        "127.0.0.1",
                        "-p",
                        Integer.toString(port),
                        "-U",
                        "kakeibo",
                        "kakeibo");

                runPg(
                        pgBin.resolve("psql"),
                        "-h",
                        "127.0.0.1",
                        "-p",
                        Integer.toString(port),
                        "-U",
                        "kakeibo",
                        "-d",
                        "kakeibo",
                        "-c",
                        "DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname = 'uuidv7') THEN "
                                + "CREATE FUNCTION pg_catalog.uuidv7() RETURNS uuid LANGUAGE sql AS 'SELECT gen_random_uuid()'; "
                                + "END IF; END $$;");

                PostgresHarness harness =
                        new PostgresHarness(
                                null,
                                clusterDir,
                                port,
                                "jdbc:postgresql://127.0.0.1:" + port + "/kakeibo",
                                "kakeibo",
                                "kakeibo");
                Runtime.getRuntime().addShutdownHook(new Thread(harness::stopLocal));
                return harness;
            } catch (Exception ex) {
                return null;
            }
        }

        private void stopLocal() {
            if (container != null) {
                container.stop();
                return;
            }
            if (localClusterDir == null) {
                return;
            }
            Path pgBin = resolveLocalPgBin();
            if (pgBin != null) {
                try {
                    runPg(
                            pgBin.resolve("pg_ctl"),
                            "-D",
                            localClusterDir.resolve("data").toString(),
                            "-m",
                            "immediate",
                            "-w",
                            "stop");
                } catch (Exception ignored) {
                }
            }
        }

        private static Path resolveLocalPgBin() {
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
                Path bin = Paths.get(candidate);
                if (Files.isExecutable(bin.resolve("initdb"))
                        && Files.isExecutable(bin.resolve("pg_ctl"))) {
                    return bin;
                }
            }
            return null;
        }

        private static void runPg(Path binary, String... args) throws Exception {
            List<String> cmd = new ArrayList<>();
            cmd.add(binary.toString());
            cmd.addAll(List.of(args));
            ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
            pb.environment().put("PGPASSWORD", "kakeibo");
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) {
                throw new IllegalStateException("Command failed: " + cmd + " -> " + output);
            }
        }
    }
}
