package kakeibo.contexts.ledger.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.finance.application.FinanceCommand;
import kakeibo.contexts.ledger.finance.application.FinanceService;
import kakeibo.contexts.ledger.finance.infrastructure.JdbcFinanceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Import({
  FinanceService.class,
  JdbcFinanceRepository.class,
  JpaAccountRepository.class,
  JpaAccountBalanceUpdater.class,
  JpaCategoryRepository.class,
  JpaTransactionRepository.class,
  kakeibo.contexts.ledger.transaction.infrastructure.messaging.OutboxTransactionEvents.class,
  kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionSourceRepository
      .class,
  kakeibo.contexts.ledger.finance.infrastructure.FinanceMutationGuard.class,
  kakeibo.contexts.ledger.finance.infrastructure.FinancialBackupAdapter.class,
  kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.class,
  kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.class,
  kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor.class,
  kakeibo.contexts.reporting.application.MonthlySnapshotCommandService.class,
  kakeibo.contexts.reporting.infrastructure.integration.MonthlySnapshotRebuildConsumer.class,
  kakeibo.contexts.reporting.infrastructure.persistence.JpaMonthlySnapshotRepository.class,
  FinanceWorkflowsPersistenceTest.Config.class
})
@org.springframework.transaction.annotation.Transactional(
    propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
class FinanceWorkflowsPersistenceTest {
  static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:16-alpine");
  static boolean started;

  @DynamicPropertySource
  static void props(DynamicPropertyRegistry r) {
    String external = System.getenv("FINANCE_TEST_DB_URL");
    if (external != null && !external.isBlank()) {
      r.add("spring.datasource.url", () -> external);
      r.add(
          "spring.datasource.username",
          () -> System.getenv().getOrDefault("FINANCE_TEST_DB_USER", "kakeibo"));
      r.add(
          "spring.datasource.password",
          () -> System.getenv().getOrDefault("FINANCE_TEST_DB_PASSWORD", "kakeibo"));
    } else {
      if (!started) {
        DB.start();
        started = true;
      }
      r.add("spring.datasource.url", DB::getJdbcUrl);
      r.add("spring.datasource.username", DB::getUsername);
      r.add("spring.datasource.password", DB::getPassword);
    }
  }

  @org.junit.jupiter.api.AfterAll
  static void stopDatabase() {
    if (started) DB.stop();
  }

  static class Config {
    @Bean
    Clock clock() {
      return new BusinessClock(
          new java.util.concurrent.atomic.AtomicReference<>(Instant.parse("2026-10-26T09:00:00Z")),
          ZoneId.of("Asia/Tokyo"));
    }

    @Bean
    ObjectMapper objectMapper() {
      return new ObjectMapper();
    }

    @Bean
    kakeibo.platform.id.UuidGenerator ids() {
      return new kakeibo.platform.id.UuidGenerator();
    }
  }

  /** Advances statement cycles while preserving the same configured business timezone. */
  static final class BusinessClock extends Clock {
    private final java.util.concurrent.atomic.AtomicReference<Instant> time;
    private final ZoneId zone;

    BusinessClock(java.util.concurrent.atomic.AtomicReference<Instant> time, ZoneId zone) {
      this.time = time;
      this.zone = zone;
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(ZoneId value) {
      return new BusinessClock(time, value);
    }

    @Override
    public Instant instant() {
      return time.get();
    }

    void set(Instant value) {
      time.set(value);
    }
  }

  @Autowired Clock testClock;
  @Autowired FinanceService service;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  @Autowired kakeibo.contexts.ledger.transaction.domain.TransactionRepository transactionRepository;
  @Autowired kakeibo.contexts.ledger.account.domain.AccountRepository accountRepository;
  @Autowired kakeibo.contexts.ledger.finance.application.FinanceRepository financeRepository;
  @Autowired kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter backupWriter;
  @Autowired kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader backupReader;
  @Autowired kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor restorer;
  UUID user, bank, card;

  @BeforeEach
  void setup() {
    ((BusinessClock) testClock).set(Instant.parse("2026-10-26T09:00:00Z"));
    user = UUID.randomUUID();
    bank = UUID.randomUUID();
    card = UUID.randomUUID();
    jdbc.update(
        "insert into users(id,email,base_currency,role) values (?,?,'JPY','USER')",
        user,
        user + "@example.test");
    for (UUID id : java.util.List.of(bank, card))
      jdbc.update(
          "insert into accounts(id,user_id,name,type,currency,starting_balance,current_balance) values (?,?,?,?,'JPY',?,?)",
          id,
          user,
          id.equals(bank) ? "Bank" : "Card",
          id.equals(bank) ? "bank" : "card",
          id.equals(bank) ? 10000 : 0,
          id.equals(bank) ? 10000 : 0);
  }

  FinanceCommand command(String key, long version, String fields) {
    return json.readValue(
        "{\"commandKey\":\"" + key + "\",\"expectedVersion\":" + version + "," + fields + "}",
        FinanceCommand.class);
  }

  String moneyFields(UUID account, String amount) {
    return "\"accountId\":\"" + account + "\",\"amount\":" + amount;
  }

  FinanceCommand reviewed(String action, FinanceCommand c) {
    var preview = service.preview(user, action, c);
    var tree = json.valueToTree(c);
    ((tools.jackson.databind.node.ObjectNode) tree).put("revision", preview.revision());
    return json.treeToValue(tree, FinanceCommand.class);
  }

  @Test
  void legacyCaseInsensitiveTypesRemainValidAndReconcileCorrectly() {
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'INCOME',1000,'JPY','2026-10-26','POSTED')",
        UUID.randomUUID(),
        user,
        bank);
    jdbc.update("update accounts set current_balance=11000 where id=?", bank);
    var preview =
        service.preview(user, "reconcile", command("legacy", 0, moneyFields(bank, "11000")));
    assertThat(preview.expectedBalance()).isEqualByComparingTo("11000");
  }

  @Test
  void reconciliationSeparatesPendingAndReplayDoesNotCreateAnotherAdjustment() {
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',500,'JPY','2026-10-26','pending')",
        UUID.randomUUID(),
        user,
        bank);
    jdbc.update("update accounts set current_balance=9500 where id=?", bank);
    var c = command("reconcile", 0, moneyFields(bank, "9000") + ",\"note\":\"Counted cash\"");
    var preview = service.preview(user, "reconcile", c);
    assertThat(preview.expectedBalance()).isEqualByComparingTo("10000");
    assertThat(preview.delta()).isEqualByComparingTo("-1000");
    var checked = reviewed("reconcile", c);
    var result = service.execute(user, "reconcile", checked);
    assertThat(service.execute(user, "reconcile", checked).id()).isEqualTo(result.id());
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("8500");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from transactions where user_id=? and type='adjustment'",
                Integer.class,
                user))
        .isEqualTo(1);
  }

  @Test
  void zeroDifferenceRecordsCheckpointWithoutCreatingZeroMoney() {
    service.execute(
        user, "reconcile", reviewed("reconcile", command("zero", 0, moneyFields(bank, "10000"))));
    assertThat(service.summary(user).reconciliations()).hasSize(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from transactions where user_id=?", Integer.class, user))
        .isZero();
  }

  @Test
  void changedLedgerInvalidatesAnOtherwiseMatchingPreview() {
    var c =
        reviewed(
            "reconcile", command("stale", 0, moneyFields(bank, "9000") + ",\"note\":\"Count\""));
    jdbc.update(
        "update accounts set starting_balance=11000,current_balance=11000 where id=?", bank);
    assertThatThrownBy(() -> service.execute(user, "reconcile", c)).hasMessageContaining("PREVIEW");
  }

  @Test
  void borrowingAndPartialRepaymentKeepPrincipalOutOfIncomeAndExpense() {
    var loan =
        service.execute(
            user,
            "create_loan",
            command(
                "borrow",
                0,
                moneyFields(bank, "100000")
                    + ",\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\""));
    var p =
        command(
            "repay", 1, moneyFields(bank, "20000") + ",\"targetId\":\"" + loan.targetId() + "\"");
    service.execute(user, "pay_loan", p);
    assertThat(service.summary(user).loans().getFirst().outstanding())
        .isEqualByComparingTo("80000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("90000");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from transactions where user_id=? and type in ('income','expense')",
                Integer.class,
                user))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select coalesce(sum(income_total),0) from monthly_currency_snapshots where user_id=?",
                BigDecimal.class,
                user))
        .isEqualByComparingTo("0");
    assertThat(
            jdbc.queryForObject(
                "select coalesce(sum(expense_total),0) from monthly_currency_snapshots where user_id=?",
                BigDecimal.class,
                user))
        .isEqualByComparingTo("0");
    assertThatThrownBy(
            () ->
                service.execute(
                    user,
                    "pay_loan",
                    command(
                        "over",
                        2,
                        moneyFields(bank, "80001") + ",\"targetId\":\"" + loan.targetId() + "\"")))
        .hasMessageContaining("Principal");
  }

  @Test
  void requestKeyCollisionDoesNotSilentlyReturnAnotherPayment() {
    var c =
        command(
            "same",
            0,
            moneyFields(bank, "1000")
                + ",\"currency\":\"JPY\",\"direction\":\"lend\",\"counterparty\":\"Friend\"");
    service.execute(user, "create_loan", c);
    assertThatThrownBy(
            () ->
                service.execute(
                    user,
                    "create_loan",
                    command(
                        "same",
                        0,
                        moneyFields(bank, "2000")
                            + ",\"currency\":\"JPY\",\"direction\":\"lend\",\"counterparty\":\"Friend\"")))
        .hasMessageContaining("IDEMPOTENCY");
  }

  @Test
  void openingLoanDoesNotManufactureCashAndOtherUserCannotReadIt() {
    service.execute(
        user,
        "create_loan",
        command(
            "opening",
            0,
            "\"amount\":5000,\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\",\"openingOnly\":true"));
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("10000");
    assertThat(service.summary(UUID.randomUUID()).loans()).isEmpty();
  }

  @Test
  void statementExcludesPendingAndExcessPaymentRemainsCredit() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    for (String status : java.util.List.of("posted", "pending")) {
      jdbc.update(
          "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',?,'JPY','2026-10-26',?)",
          UUID.randomUUID(),
          user,
          card,
          "posted".equals(status) ? 7000 : 500,
          status);
    }
    jdbc.update("update accounts set current_balance=-7500 where id=?", card);
    service.execute(user, "close_statement", command("close", 1, "\"targetId\":\"" + card + "\""));
    service.execute(
        user,
        "pay_card",
        command("pay", 2, moneyFields(bank, "8000") + ",\"targetId\":\"" + card + "\""));
    var view = service.summary(user).cards().getFirst();
    assertThat(view.statements().getFirst().charges()).isEqualByComparingTo("7000");
    assertThat(view.statements().getFirst().remaining()).isEqualByComparingTo("0");
    assertThat(view.unallocatedCredit()).isEqualByComparingTo("1000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("2000");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from transactions where user_id=? and type='transfer'",
                Integer.class,
                user))
        .isEqualTo(1);
  }

  @Test
  void initialStatementCarriesPriorDebtExactlyOnce() {
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',3000,'JPY','2026-10-25','posted')",
        UUID.randomUUID(),
        user,
        card);
    jdbc.update("update accounts set current_balance=-3000 where id=?", card);
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    service.execute(user, "close_statement", command("close", 1, "\"targetId\":\"" + card + "\""));
    assertThat(service.summary(user).cards().getFirst().statements().getFirst().charges())
        .isEqualByComparingTo("3000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, card))
        .isEqualByComparingTo("-3000");
  }

  @Test
  void conversionPreservesIdentityAndCanRestoreOriginalCashEffect() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    UUID tx = UUID.randomUUID();
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',1000,'JPY','2026-10-26','posted')",
        tx,
        user,
        bank);
    jdbc.update("update accounts set current_balance=9000 where id=?", bank);
    var conversion =
        service.execute(
            user,
            "convert",
            reviewed(
                "convert",
                command(
                    "convert",
                    1,
                    "\"transactionId\":\""
                        + tx
                        + "\",\"targetId\":\""
                        + card
                        + "\",\"kind\":\"card_payment\"")));
    assertThat(conversion.transactionIds()).containsExactly(tx);
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("9000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, card))
        .isEqualByComparingTo("1000");
    service.execute(
        user,
        "reverse",
        reviewed("reverse", command("undo", 2, "\"targetId\":\"" + conversion.id() + "\"")));
    assertThat(jdbc.queryForObject("select type from transactions where id=?", String.class, tx))
        .isEqualTo("expense");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, card))
        .isEqualByComparingTo("0");
    assertThat(financeRepository.linked(user, tx)).isFalse();
    assertThat(service.summary(user).operations()).anyMatch(o -> o.id().equals(conversion.id()));
    transactionRepository.save(
        transactionRepository
            .findActive(user, tx)
            .orElseThrow()
            .delete(java.time.OffsetDateTime.now()));
  }

  @Test
  void genericMutationCannotDeleteLinkedPrincipal() {
    var created =
        service.execute(
            user,
            "create_loan",
            command(
                "borrow",
                0,
                moneyFields(bank, "1000")
                    + ",\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\""));
    var tx =
        transactionRepository.findActive(user, created.transactionIds().getFirst()).orElseThrow();
    assertThatThrownBy(() -> transactionRepository.save(tx.delete(java.time.OffsetDateTime.now())))
        .hasMessageContaining("FINANCE_LINKED_TRANSACTION");
  }

  @Test
  void backupRoundTripRestoresLoanHistoryAndCashWithoutDuplicatingPrincipal() throws Exception {
    service.execute(
        user,
        "create_loan",
        command(
            "borrow",
            0,
            moneyFields(bank, "1000")
                + ",\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\""));
    var bytes = new java.io.ByteArrayOutputStream();
    backupWriter.write(user, bytes);
    var archive = backupReader.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
    assertThat(archive.finance().book().loans()).hasSize(1);
    restorer.executeCleanRestore(user, archive);
    assertThat(service.summary(user).loans().getFirst().outstanding()).isEqualByComparingTo("1000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("11000");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from transactions where user_id=?", Integer.class, user))
        .isEqualTo(1);
  }

  @Test
  void multipleStatementCyclesAllocateOldestDueFirstWithoutCopyingUnpaidDebt() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',1000,'JPY','2026-10-26','posted')",
        UUID.randomUUID(),
        user,
        card);
    jdbc.update("update accounts set current_balance=-1000 where id=?", card);
    service.execute(user, "close_statement", command("close1", 1, "\"targetId\":\"" + card + "\""));
    UUID first = service.summary(user).cards().getFirst().statements().getFirst().id();
    service.execute(
        user,
        "pay_card",
        command("partial", 2, moneyFields(bank, "400") + ",\"targetId\":\"" + card + "\""));
    ((BusinessClock) testClock).set(Instant.parse("2026-11-26T09:00:00Z"));
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',2000,'JPY','2026-11-01','posted')",
        UUID.randomUUID(),
        user,
        card);
    jdbc.update("update accounts set current_balance=-2600 where id=?", card);
    service.execute(user, "close_statement", command("close2", 3, "\"targetId\":\"" + card + "\""));
    service.execute(
        user,
        "pay_card",
        command("allocate", 4, moneyFields(bank, "1000") + ",\"targetId\":\"" + card + "\""));
    var view = service.summary(user).cards().getFirst();
    assertThat(view.statements()).hasSize(2);
    assertThat(view.statements().get(0).remaining()).isEqualByComparingTo("0");
    assertThat(view.statements().get(1).charges()).isEqualByComparingTo("2000");
    assertThat(view.statements().get(1).remaining()).isEqualByComparingTo("1600");
    String historical = "\"targetId\":\"" + card + "\",\"transactionId\":\"" + first + "\"";
    service.execute(
        user, "reopen_statement", reviewed("reopen_statement", command("reopen", 5, historical)));
    assertThat(service.summary(user).cards().getFirst().statements().get(1).remaining())
        .isEqualByComparingTo("600");
    service.execute(user, "close_statement", command("reclose", 6, historical));
    view = service.summary(user).cards().getFirst();
    assertThat(view.statements().get(0).dueDate()).isEqualTo(java.time.LocalDate.of(2026, 10, 27));
    assertThat(view.statements().get(1).remaining()).isEqualByComparingTo("1600");
    assertThatThrownBy(
            () ->
                service.execute(
                    user,
                    "close_statement",
                    command("duplicate", 7, "\"targetId\":\"" + card + "\"")))
        .hasMessageContaining("CLOSING_DATE");
  }

  @Test
  void activationAccountsForEarlierSameDayTransfersWithoutCountingNewPaymentsTwice() {
    jdbc.update(
        "insert into transactions(id,user_id,account_id,to_account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,?,'transfer',1000,'JPY','2026-10-26','posted')",
        UUID.randomUUID(),
        user,
        bank,
        card);
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',3000,'JPY','2026-10-26','posted')",
        UUID.randomUUID(),
        user,
        card);
    jdbc.update("update accounts set current_balance=-2000 where id=?", card);
    jdbc.update("update accounts set current_balance=9000 where id=?", bank);
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    service.execute(user, "close_statement", command("close", 1, "\"targetId\":\"" + card + "\""));
    assertThat(service.summary(user).cards().getFirst().statements().getFirst().remaining())
        .isEqualByComparingTo("2000");
    service.execute(
        user,
        "pay_card",
        command("pay", 2, moneyFields(bank, "1000") + ",\"targetId\":\"" + card + "\""));
    var view = service.summary(user).cards().getFirst();
    assertThat(view.statements().getFirst().remaining()).isEqualByComparingTo("1000");
    assertThat(view.baselineStale()).isFalse();
  }

  @Test
  void cardBackupPreservesCarryPendingChargesFeesAndExcessCreditAndRejectsTamperedDebt()
      throws Exception {
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',3000,'JPY','2026-10-25','posted')",
        UUID.randomUUID(),
        user,
        card);
    jdbc.update("update accounts set current_balance=-3000 where id=?", card);
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    for (String status : java.util.List.of("posted", "pending"))
      jdbc.update(
          "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',?,'JPY','2026-10-26',?)",
          UUID.randomUUID(),
          user,
          card,
          "posted".equals(status) ? 7000 : 500,
          status);
    jdbc.update("update accounts set current_balance=-10500 where id=?", card);
    service.execute(user, "close_statement", command("close", 1, "\"targetId\":\"" + card + "\""));
    UUID category = UUID.randomUUID();
    jdbc.update(
        "insert into categories(id,user_id,name,type) values (?,?,'Fees','expense')",
        category,
        user);
    service.execute(
        user,
        "pay_card",
        command(
            "pay",
            2,
            moneyFields(bank, "8000")
                + ",\"fee\":50,\"feeCategoryId\":\""
                + category
                + "\",\"targetId\":\""
                + card
                + "\""));
    assertThat(service.summary(user).cards().getFirst().statements().getFirst().remaining())
        .isEqualByComparingTo("2000");
    service.execute(
        user,
        "pay_card",
        command("extra", 3, moneyFields(bank, "3000") + ",\"targetId\":\"" + card + "\""));
    var bytes = new java.io.ByteArrayOutputStream();
    backupWriter.write(user, bytes);
    var archive = backupReader.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
    var tree = json.valueToTree(archive.finance());
    ((tools.jackson.databind.node.ObjectNode)
            tree.get("book").get("cards").get(0).get("statements").get(0))
        .put("charges", 1000000);
    var tampered =
        new kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader
            .ParsedBackupArchive(
            archive.manifest(),
            archive.accounts(),
            archive.categories(),
            archive.transactions(),
            archive.budgets(),
            json.treeToValue(
                tree,
                kakeibo.contexts.ledger.finance.application.FinancialBackupPort.Archive.class));
    assertThatThrownBy(() -> restorer.executeCleanRestore(user, tampered))
        .hasMessageContaining("Financial backup");
    assertThat(service.summary(user).cards().getFirst().unallocatedCredit())
        .isEqualByComparingTo("1000");
    restorer.executeCleanRestore(user, archive);
    var restored = service.summary(user).cards().getFirst();
    assertThat(restored.carriedDebt()).isEqualByComparingTo("3000");
    assertThat(restored.statements().getFirst().charges()).isEqualByComparingTo("10000");
    assertThat(restored.statements().getFirst().remaining()).isEqualByComparingTo("0");
    assertThat(restored.unallocatedCredit()).isEqualByComparingTo("1000");
    assertThat(restored.postedBalance()).isEqualByComparingTo("1000");
    assertThat(restored.bookBalance()).isEqualByComparingTo("500");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("-1050");
  }

  @Test
  void aPrincipalBackupCannotOmitItsFinancialBook() throws Exception {
    service.execute(
        user,
        "create_loan",
        command(
            "borrow",
            0,
            moneyFields(bank, "1000")
                + ",\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\""));
    var bytes = new java.io.ByteArrayOutputStream();
    backupWriter.write(user, bytes);
    var archive = backupReader.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
    var missing =
        new kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader
            .ParsedBackupArchive(
            archive.manifest(),
            archive.accounts(),
            archive.categories(),
            archive.transactions(),
            archive.budgets());
    assertThatThrownBy(() -> restorer.executeCleanRestore(user, missing))
        .hasMessageContaining("Financial backup");
    assertThat(service.summary(user).loans()).hasSize(1);
  }

  @Test
  void financialMergeNeverMapsAPaymentToAnotherDestination() throws Exception {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    service.execute(
        user,
        "pay_card",
        command("pay", 1, moneyFields(bank, "1000") + ",\"targetId\":\"" + card + "\""));
    var bytes = new java.io.ByteArrayOutputStream();
    backupWriter.write(user, bytes);
    var archive = backupReader.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
    UUID other = UUID.randomUUID(),
        otherBank = UUID.randomUUID(),
        otherCard = UUID.randomUUID(),
        wallet = UUID.randomUUID();
    jdbc.update(
        "insert into users(id,email,base_currency,role) values (?,?,'JPY','USER')",
        other,
        other + "@example.test");
    for (UUID id : java.util.List.of(otherBank, otherCard, wallet))
      jdbc.update(
          "insert into accounts(id,user_id,name,type,currency,starting_balance,current_balance) values (?,?,?,?,'JPY',0,0)",
          id,
          other,
          id.equals(otherBank) ? "Bank" : id.equals(otherCard) ? "Card" : "Wallet",
          id.equals(otherCard) ? "card" : "bank");
    jdbc.update(
        "insert into transactions(id,user_id,account_id,to_account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,?,'transfer',1000,'JPY','2026-10-26','posted')",
        UUID.randomUUID(),
        other,
        otherBank,
        wallet);
    assertThatThrownBy(() -> restorer.executeMergeRestore(other, archive))
        .hasMessageContaining("Unsafe financial transaction merge");
    assertThat(service.summary(other).cards()).isEmpty();
  }

  @Test
  void financeMergeRebuildsAnExistingAccountFromItsOwnBaselineAndCombinedLedger() throws Exception {
    service.execute(
        user,
        "create_loan",
        command(
            "borrow",
            0,
            moneyFields(bank, "1000")
                + ",\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\""));
    var bytes = new java.io.ByteArrayOutputStream();
    backupWriter.write(user, bytes);
    var archive = backupReader.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
    UUID other = UUID.randomUUID(), otherBank = UUID.randomUUID();
    jdbc.update(
        "insert into users(id,email,base_currency,role) values (?,?,'JPY','USER')",
        other,
        other + "@example.test");
    jdbc.update(
        "insert into accounts(id,user_id,name,type,currency,starting_balance,current_balance) values (?,?,'Bank','bank','JPY',10000,9100)",
        otherBank,
        other);
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',900,'JPY','2026-10-25','posted')",
        UUID.randomUUID(),
        other,
        otherBank);
    restorer.executeMergeRestore(other, archive);
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, otherBank))
        .isEqualByComparingTo("10100");
    assertThat(service.summary(other).loans().getFirst().outstanding())
        .isEqualByComparingTo("1000");
  }

  @Test
  void genericAdjustmentCannotChangeAConfiguredCreditLiability() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    var account = accountRepository.requireOwned(user, card);
    var adjustment =
        kakeibo.contexts.ledger.transaction.domain.Transaction.recordFinancialEntry(
            UUID.randomUUID(),
            user,
            card,
            account.currency(),
            kakeibo.contexts.ledger.transaction.domain.TransactionType.ADJUSTMENT,
            new kakeibo.contexts.ledger.transaction.domain.Money(
                new BigDecimal("1000"), account.currency()),
            java.time.LocalDate.of(2026, 10, 26),
            "Correction",
            java.time.OffsetDateTime.now());
    assertThatThrownBy(() -> transactionRepository.save(adjustment))
        .hasMessageContaining("credit-card statement workflow");
  }

  @Test
  void closedStatementCannotBeChangedThroughConversion() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    UUID tx = UUID.randomUUID();
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',1000,'JPY','2026-10-26','posted')",
        tx,
        user,
        card);
    jdbc.update("update accounts set current_balance=-1000 where id=?", card);
    service.execute(user, "close_statement", command("close", 1, "\"targetId\":\"" + card + "\""));
    assertThatThrownBy(
            () ->
                service.preview(
                    user,
                    "convert",
                    command(
                        "convert",
                        2,
                        "\"transactionId\":\""
                            + tx
                            + "\",\"kind\":\"adjustment\",\"note\":\"Correction\"")))
        .hasMessageContaining("STATEMENT_REOPEN_REQUIRED");
  }

  @Test
  void emptyLoanCanLinkHistoricalDisbursementWithoutDuplicatingCash() {
    UUID tx = UUID.randomUUID();
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'income',1000,'JPY','2026-10-26','posted')",
        tx,
        user,
        bank);
    jdbc.update("update accounts set current_balance=11000 where id=?", bank);
    var loan =
        service.execute(
            user,
            "create_loan",
            command(
                "existing",
                0,
                "\"amount\":0,\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\",\"openingOnly\":true"));
    service.execute(
        user,
        "convert",
        reviewed(
            "convert",
            command(
                "link",
                1,
                "\"transactionId\":\""
                    + tx
                    + "\",\"targetId\":\""
                    + loan.targetId()
                    + "\",\"kind\":\"loan_draw\"")));
    assertThat(service.summary(user).loans().getFirst().outstanding()).isEqualByComparingTo("1000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("11000");
  }

  @Test
  void paymentPreviewShowsBothAccountEffectsBeforeConfirmation() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    var preview =
        json.valueToTree(
            service.preview(
                user,
                "pay_card",
                command("pay", 1, moneyFields(bank, "2000") + ",\"targetId\":\"" + card + "\"")));
    assertThat(preview.has("effects")).isTrue();
    assertThat(preview.get("effects").size()).isEqualTo(2);
  }

  @Test
  void creditProfileCannotBeSilentlyChangedToCash() {
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    var a = accountRepository.requireOwned(user, card);
    assertThatThrownBy(
            () ->
                accountRepository.save(
                    a.withMetadata(
                        a.name(),
                        kakeibo.contexts.ledger.account.domain.AccountType.CASH,
                        a.currency(),
                        a.icon(),
                        a.color(),
                        java.time.OffsetDateTime.now(),
                        a.provider())))
        .hasMessageContaining("FINANCE_ACCOUNT_METADATA");
  }

  @Test
  void borrowingAddsALiabilityAndLendingAddsAReceivable() {
    service.execute(
        user,
        "create_loan",
        command(
            "debt",
            0,
            "\"amount\":5000,\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\",\"openingOnly\":true"));
    var positions =
        new kakeibo.contexts.reporting.infrastructure.integration.LedgerFinancialPositions(
                financeRepository)
            .positions(user);
    assertThat(positions.getFirst().balance()).isEqualByComparingTo("-5000");
    service.execute(
        user,
        "create_loan",
        command(
            "asset",
            1,
            "\"amount\":2000,\"currency\":\"JPY\",\"direction\":\"lend\",\"counterparty\":\"Friend B\",\"openingOnly\":true"));
    assertThat(
            new kakeibo.contexts.reporting.infrastructure.integration.LedgerFinancialPositions(
                    financeRepository)
                .positions(user))
        .anySatisfy(p -> assertThat(p.balance()).isEqualByComparingTo("2000"));
  }

  @Test
  void invalidFeeRollsBackPrincipalAndOperationTogether() {
    var loan =
        service.execute(
            user,
            "create_loan",
            command(
                "debt",
                0,
                "\"amount\":5000,\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\",\"openingOnly\":true"));
    assertThatThrownBy(
            () ->
                service.execute(
                    user,
                    "pay_loan",
                    command(
                        "bad",
                        1,
                        moneyFields(bank, "1000")
                            + ",\"fee\":100,\"feeCategoryId\":\""
                            + UUID.randomUUID()
                            + "\",\"targetId\":\""
                            + loan.targetId()
                            + "\"")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(service.summary(user).version()).isEqualTo(1);
    assertThat(service.summary(user).loans().getFirst().outstanding()).isEqualByComparingTo("5000");
    assertThat(
            jdbc.queryForObject(
                "select current_balance from accounts where id=?", BigDecimal.class, bank))
        .isEqualByComparingTo("10000");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from transactions where user_id=?", Integer.class, user))
        .isZero();
  }

  @Test
  void concurrentFinanceCommandsAcceptOnlyOneCurrentVersion() throws Exception {
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var latch = new java.util.concurrent.CountDownLatch(1);
      var futures = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
      for (String key : java.util.List.of("one", "two"))
        futures.add(
            pool.submit(
                () -> {
                  latch.await();
                  try {
                    service.execute(
                        user,
                        "create_loan",
                        command(
                            key,
                            0,
                            moneyFields(bank, "1000")
                                + ",\"currency\":\"JPY\",\"direction\":\"borrow\",\"counterparty\":\"Friend\""));
                    return true;
                  } catch (kakeibo.sharedkernel.application.ConflictException expected) {
                    return false;
                  }
                }));
      latch.countDown();
      int successes = 0;
      for (var future : futures)
        if (future.get(30, java.util.concurrent.TimeUnit.SECONDS)) successes++;
      assertThat(successes).isEqualTo(1);
      assertThat(service.summary(user).loans()).hasSize(1);
      assertThat(
              jdbc.queryForObject(
                  "select current_balance from accounts where id=?", BigDecimal.class, bank))
          .isEqualByComparingTo("11000");
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void conversionRespectsStrictSourceLocksForEveryBankProvider() {
    UUID tx = UUID.randomUUID();
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',1000,'JPY','2026-10-26','posted')",
        tx,
        user,
        bank);
    jdbc.update(
        "insert into transaction_source_metadata(transaction_id,source_type,provider,provider_code,source_mode) values (?,'bank','SMBC',102,1)",
        tx);
    assertThatThrownBy(
            () ->
                service.preview(
                    user,
                    "convert",
                    command(
                        "locked",
                        0,
                        "\"transactionId\":\""
                            + tx
                            + "\",\"kind\":\"adjustment\",\"note\":\"Reviewed\"")))
        .hasMessageContaining("SOURCE_UNLOCK");
  }

  @Test
  void changedHistoricalCarryCanBeExplicitlyReconciledAfterReopening() {
    UUID tx = UUID.randomUUID();
    jdbc.update(
        "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status) values (?,?,?,'expense',3000,'JPY','2026-10-25','posted')",
        tx,
        user,
        card);
    jdbc.update("update accounts set current_balance=-3000 where id=?", card);
    service.execute(
        user,
        "activate_card",
        reviewed(
            "activate_card",
            command(
                "activate", 0, "\"accountId\":\"" + card + "\",\"closingDay\":26,\"dueDay\":27")));
    service.execute(user, "close_statement", command("close", 1, "\"targetId\":\"" + card + "\""));
    jdbc.update("update transactions set amount=4000 where id=?", tx);
    jdbc.update("update accounts set current_balance=-4000 where id=?", card);
    assertThat(service.summary(user).cards().getFirst().baselineStale()).isTrue();
    String fields = "\"targetId\":\"" + card + "\"";
    assertThatThrownBy(
            () ->
                service.execute(
                    user, "rebase_card", reviewed("rebase_card", command("rebase", 2, fields))))
        .hasMessageContaining("STATEMENT_REOPEN");
    UUID statement = service.summary(user).cards().getFirst().statements().getFirst().id();
    service.execute(
        user,
        "reopen_statement",
        reviewed(
            "reopen_statement",
            command("reopen", 2, fields + ",\"transactionId\":\"" + statement + "\"")));
    service.execute(user, "rebase_card", reviewed("rebase_card", command("rebase2", 3, fields)));
    service.execute(
        user,
        "close_statement",
        command("reclose", 4, fields + ",\"transactionId\":\"" + statement + "\""));
    var view = service.summary(user).cards().getFirst();
    assertThat(view.baselineStale()).isFalse();
    assertThat(view.statements().getFirst().remaining()).isEqualByComparingTo("4000");
  }
}
