package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.receipt.application.ReceiptCommandService.DraftItemPatch;
import kakeibo.contexts.receipt.application.ReceiptCommandService.IdempotencyConflictException;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ReceiptConflictException;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UpdateDraftPatchCommand;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptPostingJpaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        classes = KakeiboApplication.class,
        properties = {
            "app.bank-imports.mongo.reconciliation-delay-ms=36000000",
            "receipt.outbox.enabled=false"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptPostingConcurrencyTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private ReceiptCommandService commandService;

    @Autowired private ReceiptJpaRepository receiptRepo;

    @Autowired private ReceiptPostingJpaRepository postingRepo;

    @Autowired private JdbcTemplate jdbcTemplate;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(4);
    }

    @AfterEach
    void tearDown() throws Exception {
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName(
            "Concurrent confirms with different keys produce exactly one posting and one ledger tx")
    void concurrentConfirmsWithDifferentKeysProduceExactlyOnePostingAndOneLedgerTx()
            throws Exception {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        UUID receiptId = fixture.receiptId();
        String ownerId = fixture.ownerId();
        ReceiptConfirmCommand command =
                new ReceiptConfirmCommand(
                        "Lawson",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("1200.00"),
                        fixture.accountId(),
                        fixture.categoryId(),
                        "Snacks");

        int threads = 2;
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<UUID>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final String idemKey = "diff-key-" + i + "-" + UUID.randomUUID();
            futures.add(
                    executor.submit(
                            () -> {
                                startLatch.await();
                                return commandService.confirmReceipt(receiptId, ownerId, command, idemKey);
                            }));
        }
        startLatch.countDown();

        int successes = 0;
        int conflicts = 0;
        UUID committedTxId = null;

        for (Future<UUID> future : futures) {
            try {
                UUID txId = future.get(10, TimeUnit.SECONDS);
                successes++;
                committedTxId = txId;
            } catch (ExecutionException e) {
                assertThat(e.getCause()).isInstanceOf(ReceiptConflictException.class);
                conflicts++;
            }
        }

        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);
        assertThat(committedTxId).isNotNull();

        int postingCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?", Integer.class, receiptId);
        assertThat(postingCount).isEqualTo(1);

        int ledgerCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM transactions WHERE id = ?", Integer.class, committedTxId);
        assertThat(ledgerCount).isEqualTo(1);

        String receiptState =
                jdbcTemplate.queryForObject(
                        "SELECT state FROM receipts WHERE id = ?", String.class, receiptId);
        assertThat(receiptState).isEqualTo(ReceiptState.POSTED.name());
    }

    @Test
    @DisplayName("Concurrent confirms with same key return identical transaction id via replay")
    void concurrentConfirmsWithSameKeyReturnIdenticalTransactionIdViaReplay() throws Exception {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        String sameKey = "same-idempotency-key-" + UUID.randomUUID();
        ReceiptConfirmCommand command =
                new ReceiptConfirmCommand(
                        "Lawson",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("1200.00"),
                        fixture.accountId(),
                        fixture.categoryId(),
                        "Snacks");

        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<UUID>> futures = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            futures.add(
                    executor.submit(
                            () -> {
                                startLatch.await();
                                return commandService.confirmReceipt(
                                        fixture.receiptId(), fixture.ownerId(), command, sameKey);
                            }));
        }
        startLatch.countDown();

        UUID tx1 = futures.get(0).get(10, TimeUnit.SECONDS);
        UUID tx2 = futures.get(1).get(10, TimeUnit.SECONDS);

        assertThat(tx1).isEqualTo(tx2);

        int postingCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?",
                        Integer.class,
                        fixture.receiptId());
        assertThat(postingCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Lost response replay returns stored response without calling ledger again")
    void lostResponseReplayReturnsStoredResponseWithoutCallingLedgerAgain() {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        String idemKey = "retry-after-lost-response-" + UUID.randomUUID();
        ReceiptConfirmCommand command =
                new ReceiptConfirmCommand(
                        "Lawson",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("1200.00"),
                        fixture.accountId(),
                        fixture.categoryId(),
                        "Snacks");

        UUID firstTxId =
                commandService.confirmReceipt(fixture.receiptId(), fixture.ownerId(), command, idemKey);

        UUID secondTxId =
                commandService.confirmReceipt(fixture.receiptId(), fixture.ownerId(), command, idemKey);

        assertThat(secondTxId).isEqualTo(firstTxId);

        int postingCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?",
                        Integer.class,
                        fixture.receiptId());
        assertThat(postingCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Two different receipts cannot use the same idempotency key")
    void twoDifferentReceiptsCannotUseSameIdempotencyKey() {
        ReadyReceiptFixture fixture1 = seedValidReadyReceiptFixture();
        UUID ownerUuid = UUID.fromString(fixture1.ownerId());
        ReadyReceiptFixture fixture2 =
                seedAnotherReceiptForUser(ownerUuid, fixture1.accountId(), fixture1.categoryId());

        String sharedKey = "cross-receipt-key-" + UUID.randomUUID();
        ReceiptConfirmCommand cmd1 =
                new ReceiptConfirmCommand(
                        "Store 1",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("500.00"),
                        fixture1.accountId(),
                        fixture1.categoryId(),
                        "Note 1");

        ReceiptConfirmCommand cmd2 =
                new ReceiptConfirmCommand(
                        "Store 2",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("600.00"),
                        fixture2.accountId(),
                        fixture2.categoryId(),
                        "Note 2");

        // First confirm succeeds
        UUID tx1 =
                commandService.confirmReceipt(fixture1.receiptId(), fixture1.ownerId(), cmd1, sharedKey);
        assertThat(tx1).isNotNull();

        // Second confirm with same key for different receipt fails with IdempotencyConflictException
        assertThatThrownBy(
                        () ->
                                commandService.confirmReceipt(
                                        fixture2.receiptId(), fixture2.ownerId(), cmd2, sharedKey))
                .isInstanceOf(IdempotencyConflictException.class);

        // Verify receipt 2 was NOT posted and remains in REVIEW_READY
        String r2State =
                jdbcTemplate.queryForObject(
                        "SELECT state FROM receipts WHERE id = ?", String.class, fixture2.receiptId());
        assertThat(r2State).isEqualTo("REVIEW_READY");
    }

    @Test
    @DisplayName("Patch draft replays stored response when idempotency key already succeeded")
    void patchDraftReplaysWhenIdempotencyKeyAlreadySucceeded() {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        UUID ownerUuid = UUID.fromString(fixture.ownerId());
        String patchKey = "patch-key-" + UUID.randomUUID();

        UpdateDraftPatchCommand patch = merchantNameOnlyPatch("Updated Merchant");

        // Initial patch succeeds, version 1 -> 2
        ReceiptDraft draft1 =
                commandService.patchDraft(fixture.receiptId(), ownerUuid, 1L, patch, patchKey);
        assertThat(draft1.getVersion()).isEqualTo(2L);
        assertThat(draft1.getMerchantName()).isEqualTo("Updated Merchant");

        // Retrying the patch with the same key and expectedVersion=1 replays without version conflict
        ReceiptDraft draft2 =
                commandService.patchDraft(fixture.receiptId(), ownerUuid, 1L, patch, patchKey);
        assertThat(draft2.getVersion()).isEqualTo(2L);
        assertThat(draft2.getMerchantName()).isEqualTo("Updated Merchant");
    }

    @Test
    @DisplayName("Patch draft rejects when idempotency key reused with different payload")
    void patchDraftRejectsWhenIdempotencyKeyReusedWithDifferentPayload() {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        UUID ownerUuid = UUID.fromString(fixture.ownerId());
        String patchKey = "patch-key-mismatch-" + UUID.randomUUID();

        UpdateDraftPatchCommand patch1 = merchantNameOnlyPatch("Merchant A");
        UpdateDraftPatchCommand patch2 = merchantNameOnlyPatch("Merchant B");

        commandService.patchDraft(fixture.receiptId(), ownerUuid, 1L, patch1, patchKey);

        assertThatThrownBy(
                        () -> commandService.patchDraft(fixture.receiptId(), ownerUuid, 1L, patch2, patchKey))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    private static UpdateDraftPatchCommand merchantNameOnlyPatch(String merchantName) {
        LocalDate unchangedDate = null;
        String unchangedCurrency = null;
        BigDecimal unchangedTotalAmount = null;
        UUID unchangedAccountId = null;
        UUID unchangedCategoryId = null;
        String unchangedNote = null;
        List<DraftItemPatch> unchangedItems = null;
        return new UpdateDraftPatchCommand(
                Set.of("merchantName"),
                merchantName,
                unchangedDate,
                unchangedCurrency,
                unchangedTotalAmount,
                unchangedAccountId,
                unchangedCategoryId,
                unchangedNote,
                unchangedItems);
    }

    private ReadyReceiptFixture seedAnotherReceiptForUser(
            UUID ownerUuid, UUID accountId, UUID categoryId) {
        UUID receiptId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO receipts (id, owner_id, state, version, expected_asset_count, current_draft_id,"
                        + " created_at, updated_at) VALUES (?, ?, 'REVIEW_READY', 1, 1, ?, now(), now())",
                receiptId,
                ownerUuid,
                draftId);

        jdbcTemplate.update(
                "INSERT INTO receipt_drafts (id, receipt_id, version, merchant_name, transaction_date,"
                        + " total_amount, currency, account_id, category_id, status, validation_warnings,"
                        + " created_at, updated_at) VALUES (?, ?, 1, 'Lawson', CURRENT_DATE, 1200.00, 'JPY', ?,"
                        + " ?, 'ACTIVE', '[]'::jsonb, now(), now())",
                draftId,
                receiptId,
                accountId,
                categoryId);

        return new ReadyReceiptFixture(receiptId, ownerUuid.toString(), accountId, categoryId);
    }

    private ReadyReceiptFixture seedValidReadyReceiptFixture() {
        UUID ownerUuid = UUID.randomUUID();
        String ownerId = ownerUuid.toString();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();

        // 1. Seed user in users table
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, created_at, updated_at) "
                        + "VALUES (?, ?, 'hash', now(), now()) ON CONFLICT (id) DO NOTHING",
                ownerUuid,
                ownerId + "@example.com");

        // 2. Seed active JPY account in accounts table
        jdbcTemplate.update(
                "INSERT INTO accounts (id, user_id, name, type, currency, starting_balance, current_balance, created_at,"
                        + " updated_at) VALUES (?, ?, 'Wallet', 'CASH', 'JPY', 10000.00, 10000.00, now(), now())",
                accountId,
                ownerUuid);

        // 3. Seed category in categories table
        jdbcTemplate.update(
                "INSERT INTO categories (id, user_id, name, type, created_at, updated_at) "
                        + "VALUES (?, ?, 'Food', 'EXPENSE', now(), now())",
                categoryId,
                ownerUuid);

        // 4. Seed receipt in REVIEW_READY state in receipts table
        jdbcTemplate.update(
                "INSERT INTO receipts (id, owner_id, state, version, expected_asset_count, current_draft_id,"
                        + " created_at, updated_at) VALUES (?, ?, 'REVIEW_READY', 1, 1, ?, now(), now())",
                receiptId,
                ownerUuid,
                draftId);

        // 5. Seed receipt draft matching REVIEW_READY state
        jdbcTemplate.update(
                "INSERT INTO receipt_drafts (id, receipt_id, version, merchant_name, transaction_date,"
                        + " total_amount, currency, account_id, category_id, status, validation_warnings,"
                        + " created_at, updated_at) VALUES (?, ?, 1, 'Lawson', CURRENT_DATE, 1200.00, 'JPY', ?,"
                        + " ?, 'ACTIVE', '[]'::jsonb, now(), now())",
                draftId,
                receiptId,
                accountId,
                categoryId);

        return new ReadyReceiptFixture(receiptId, ownerId, accountId, categoryId);
    }

    private record ReadyReceiptFixture(
            UUID receiptId, String ownerId, UUID accountId, UUID categoryId) {}
}
