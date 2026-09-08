package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.receipt.application.ReceiptCommandService;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ReceiptConflictException;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmCommand;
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

@SpringBootTest(
    classes = KakeiboApplication.class,
    properties = {
      "app.bank-imports.mongo.reconciliation-delay-ms=36000000",
      "receipt.outbox.enabled=false"
    })
class ReceiptPostingConcurrencyTest {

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
