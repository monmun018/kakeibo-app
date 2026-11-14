package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.infrastructure.messaging.MailImportMessagingProperties;
import kakeibo.contexts.imports.mail.infrastructure.messaging.MailImportOutboxPublisherJob;
import kakeibo.contexts.imports.mail.infrastructure.messaging.TransactionDeletedConsumer;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailCandidateRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailCandidateJpaRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportCandidateEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.transaction.application.DeleteEntryCommand;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionEvents;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.ledger.transaction.infrastructure.messaging.OutboxTransactionEvents;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionCommandLog;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionWriteFactRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionCommandRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/** Exercises candidate review and Ledger deletion atomicity against real PostgreSQL. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Import({
    JpaMailCandidateRepository.class,
    MailImportMessagingProperties.class,
    MailImportCandidateLedgerIntegrationTest.JsonConfiguration.class
})
class MailImportCandidateLedgerIntegrationTest {
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 9, 12, 0, 0, 0, ZoneOffset.UTC);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_mail_import_task8")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    /**
     * Binds the Testcontainers PostgreSQL JDBC URL, username, and password to Spring datasource
     * test properties before the application context starts.
     */
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @org.springframework.beans.factory.annotation.Autowired private UserJpaRepository users;
    @org.springframework.beans.factory.annotation.Autowired private AccountJpaRepository accounts;
    @org.springframework.beans.factory.annotation.Autowired private CategoryJpaRepository categories;

    @org.springframework.beans.factory.annotation.Autowired
    private MailCandidateJpaRepository candidates;

    @org.springframework.beans.factory.annotation.Autowired
    private TransactionJpaRepository transactions;

    @org.springframework.beans.factory.annotation.Autowired
    private TransactionCommandRepository commands;

    @org.springframework.beans.factory.annotation.Autowired
    private TransactionSourceMetadataRepository sourceMetadata;

    @org.springframework.beans.factory.annotation.Autowired private OutboxEventRepository outbox;
    @org.springframework.beans.factory.annotation.Autowired private EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired
    private PlatformTransactionManager transactionManager;

    @org.springframework.beans.factory.annotation.Autowired private ObjectMapper json;

    @org.springframework.beans.factory.annotation.Autowired
    private MailImportMessagingProperties properties;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentConfirmFencesTheStaleVersionAndCreatesOneCanonicalTransaction() throws Exception {
        Fixture fixture = fixture();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            List<Future<String>> results =
                    List.of(
                            executor.submit(() -> confirmAfterBarrier(fixture, ready, start)),
                            executor.submit(() -> confirmAfterBarrier(fixture, ready, start)));
            ready.await();
            start.countDown();
            assertThat(results.stream().map(this::resultOf).toList())
                    .containsExactlyInAnyOrder("CONFIRMED", "VERSION_CONFLICT");
        }
        entityManager.clear();
        MailImportCandidateEntity candidate = candidates.findById(fixture.candidateId()).orElseThrow();
        assertThat(candidate.getStatus()).isEqualTo("CONFIRMED");
        assertThat(candidate.getVersion()).isEqualTo(1);
        assertThat(candidate.getActiveTransactionId()).isNotNull();
        assertThat(transactions.findByUserId(fixture.userId()))
                .singleElement()
                .satisfies(
                        transaction -> {
                            assertThat(transaction.getIdempotencyKey())
                                    .isEqualTo("mail-candidate:" + fixture.candidateId() + ":1");
                            assertThat(transaction.getType()).isEqualTo("expense");
                            assertThat(transaction.getCurrency()).isEqualTo("JPY");
                            assertThat(transaction.getAmount()).isEqualByComparingTo("1200");
                            assertThat(transaction.getCounterpartyName()).isEqualTo("Mercari");
                            assertThat(transaction.getNote()).isEqualTo("reviewed");
                            assertThat(transaction.getCategory().getId()).isEqualTo(fixture.categoryId());
                            var metadata = sourceMetadata.findByTransactionId(transaction.getId()).orElseThrow();
                            assertThat(metadata.getSourceType()).isEqualTo("mail");
                            assertThat(metadata.getProvider()).isEqualTo("mercari");
                            assertThat(metadata.getProviderTransactionId()).isEqualTo("provider-transaction");
                            assertThat(metadata.getSourceRowHash()).isEqualTo("f".repeat(64));
                        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void invalidLedgerTargetRollsBackTheCandidateConfirmationWithoutPartialLedgerState() {
        Fixture fixture = fixture();
        CandidateReviewUpdate invalid = update(UUID.randomUUID(), fixture.categoryId());

        assertThatThrownBy(
                        () ->
                                inTransaction(
                                        () ->
                                                fixture
                                                        .candidates()
                                                        .confirm(fixture.userId(), fixture.candidateId(), 0, invalid)))
                .isInstanceOf(RuntimeException.class);

        entityManager.clear();
        assertThat(candidates.findById(fixture.candidateId()).orElseThrow().getStatus())
                .isEqualTo("PENDING_REVIEW");
        assertThat(transactions.findByUserId(fixture.userId())).isEmpty();
        assertThat(
                        outbox.findAll().stream().filter(event -> event.getUserId().equals(fixture.userId())))
                .isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void invalidReviewTargetsDoNotPersistAnyPatchFields() {
        Fixture fixture = fixture();
        AccountEntity usdAccount = createAccount(fixture.userId(), "USD", new BigDecimal("10000"));
        CategoryEntity incomeCategory = createCategory(fixture.userId(), "INCOME");

        assertThatThrownBy(
                        () ->
                                inTransaction(
                                        () ->
                                                fixture
                                                        .candidates()
                                                        .update(
                                                                fixture.userId(),
                                                                fixture.candidateId(),
                                                                0,
                                                                update(usdAccount.getId(), fixture.categoryId()))))
                .isInstanceOf(MailImportAccountCurrencyMismatchException.class);
        assertCandidateReviewIsUnchanged(fixture.candidateId());

        assertThatThrownBy(
                        () ->
                                inTransaction(
                                        () ->
                                                fixture
                                                        .candidates()
                                                        .update(
                                                                fixture.userId(),
                                                                fixture.candidateId(),
                                                                0,
                                                                update(fixture.accountId(), incomeCategory.getId()))))
                .isInstanceOf(MailImportInvalidCandidateReviewException.class);
        assertCandidateReviewIsUnchanged(fixture.candidateId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void bulkConfirmCommitsTheValidItemWhenTheNextItemHasAStaleVersion() {
        Fixture fixture = fixture();
        MailCandidateCommandService.BulkCandidateAction valid =
                new MailCandidateCommandService.BulkCandidateAction(fixture.candidateId(), 0);
        MailCandidateCommandService.BulkCandidateAction stale =
                new MailCandidateCommandService.BulkCandidateAction(fixture.candidateId(), 0);

        MailCandidateCommandService.BulkCandidateActionResult result =
                fixture
                        .candidates()
                        .bulkConfirm(
                                fixture.userId(),
                                List.of(valid, stale),
                                update(fixture.accountId(), fixture.categoryId()));

        assertThat(result.outcomes())
                .extracting(MailCandidateCommandService.BulkCandidateOutcome::status)
                .containsExactly("SUCCEEDED", "VERSION_CONFLICT");
        assertThat(transactions.findByUserId(fixture.userId())).hasSize(1);
        assertThat(candidates.findById(fixture.candidateId()).orElseThrow().getStatus())
                .isEqualTo("CONFIRMED");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void deleteCommitsSoftDeleteBalanceCommandAndOutboxTogetherAndPublisherSendsOnce() {
        Fixture fixture = fixture();
        UUID transactionId =
                inTransaction(
                        () -> fixture.ledger().recordImportedTransaction(transactionCommand(fixture)));
        entityManager.clear();
        assertThat(accounts.findById(fixture.accountId()).orElseThrow().getCurrentBalance())
                .isEqualByComparingTo("8800");

        inTransaction(
                () -> {
                    fixture
                            .ledger()
                            .deleteEntry(new DeleteEntryCommand(fixture.userId(), "delete-task8", transactionId));
                    return null;
                });
        entityManager.clear();
        assertThat(transactions.findById(transactionId).orElseThrow().getDeletedAt()).isNotNull();
        assertThat(accounts.findById(fixture.accountId()).orElseThrow().getCurrentBalance())
                .isEqualByComparingTo("10000");
        assertThat(
                        commands.findAll().stream()
                                .filter(command -> "delete-task8".equals(command.getCommandKey())))
                .hasSize(1);
        assertThat(
                        outbox.findAll().stream()
                                .filter(event -> transactionId.equals(event.getAggregateId()))
                                .filter(event -> "ledger.transaction.deleted.v1".equals(event.getRoutingKey())))
                .singleElement()
                .satisfies(
                        event -> {
                            assertThat(event.getRoutingKey()).isEqualTo("ledger.transaction.deleted.v1");
                            assertThat(event.getStatus()).isEqualTo("PENDING");
                        });

        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        MailImportOutboxPublisherJob publisher =
                new MailImportOutboxPublisherJob(outbox, rabbit, properties);
        inTransaction(
                () -> {
                    publisher.publishPendingEvents();
                    return null;
                });
        inTransaction(
                () -> {
                    publisher.publishPendingEvents();
                    return null;
                });
        verify(rabbit, times(1))
                .convertAndSend(
                        eq(properties.getExchange()), eq("ledger.transaction.deleted.v1"), anyString());
        assertThat(
                        outbox.findAll().stream()
                                .filter(event -> transactionId.equals(event.getAggregateId()))
                                .filter(event -> "ledger.transaction.deleted.v1".equals(event.getRoutingKey())))
                .singleElement()
                .satisfies(event -> assertThat(event.getStatus()).isEqualTo("PUBLISHED"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void deletionOutboxFailureRollsBackTheSoftDeleteBalanceAndCommand() {
        Fixture fixture = fixture();
        UUID transactionId =
                inTransaction(
                        () -> fixture.ledger().recordImportedTransaction(transactionCommand(fixture)));
        inTransaction(
                () -> {
                    outbox.deleteAll();
                    return null;
                });
        TransactionEvents throwingOutbox =
                new TransactionEvents() {
                    @Override
                    public void append(TransactionDeletedV1 event) {
                        throw new IllegalStateException("outbox unavailable");
                    }

                    @Override
                    public void append(TransactionBudgetImpactChangedV1 event) {
                        throw new IllegalStateException("outbox unavailable");
                    }
                };
        TransactionCommandService failingLedger = canonicalService(throwingOutbox);

        assertThatThrownBy(
                        () ->
                                inTransaction(
                                        () -> {
                                            failingLedger.deleteEntry(
                                                    new DeleteEntryCommand(
                                                            fixture.userId(), "delete-fails-task8", transactionId));
                                            return null;
                                        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox unavailable");

        entityManager.clear();
        assertThat(transactions.findById(transactionId).orElseThrow().getDeletedAt()).isNull();
        assertThat(accounts.findById(fixture.accountId()).orElseThrow().getCurrentBalance())
                .isEqualByComparingTo("8800");
        assertThat(commands.findAll().stream().map(command -> command.getCommandKey()))
                .doesNotContain("delete-fails-task8");
        assertThat(outbox.findAll()).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void deletionDeliveryDefersOnlyTheMatchingConfirmationOnceAndReconfirmUsesGenerationTwo() {
        Fixture fixture = fixture();
        UUID first =
                inTransaction(
                        () ->
                                fixture
                                        .candidates()
                                        .confirm(
                                                fixture.userId(),
                                                fixture.candidateId(),
                                                0,
                                                update(fixture.accountId(), fixture.categoryId()))
                                        .candidateId());
        UUID transactionId =
                candidates.findById(fixture.candidateId()).orElseThrow().getActiveTransactionId();
        assertThat(first).isEqualTo(fixture.candidateId());

        inTransaction(
                () -> {
                    fixture
                            .candidates()
                            .onTransactionDeleted(
                                    new kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1(
                                            UUID.randomUUID(), UUID.randomUUID(), fixture.userId(), NOW));
                    return null;
                });
        entityManager.clear();
        assertThat(candidates.findById(fixture.candidateId()).orElseThrow().getStatus())
                .isEqualTo("CONFIRMED");

        inTransaction(
                () -> {
                    fixture
                            .candidates()
                            .onTransactionDeleted(
                                    new kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1(
                                            UUID.randomUUID(), transactionId, fixture.userId(), NOW));
                    return null;
                });
        inTransaction(
                () -> {
                    fixture
                            .candidates()
                            .onTransactionDeleted(
                                    new kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1(
                                            UUID.randomUUID(), transactionId, fixture.userId(), NOW));
                    return null;
                });
        entityManager.clear();
        MailImportCandidateEntity deferred = candidates.findById(fixture.candidateId()).orElseThrow();
        assertThat(deferred.getStatus()).isEqualTo("DEFERRED");
        assertThat(deferred.getActiveTransactionId()).isNull();
        assertThat(deferred.getLastConfirmedTransactionId()).isEqualTo(transactionId);
        assertThat(deferred.getConfirmationGeneration()).isEqualTo(2);
        assertThat(deferred.getVersion()).isEqualTo(2);

        inTransaction(
                () ->
                        fixture
                                .candidates()
                                .confirm(
                                        fixture.userId(),
                                        fixture.candidateId(),
                                        2,
                                        update(fixture.accountId(), fixture.categoryId())));
        assertThat(transactions.findByUserId(fixture.userId()))
                .extracting(TransactionEntity::getIdempotencyKey)
                .contains("mail-candidate:" + fixture.candidateId() + ":2");

        TransactionDeletedConsumer consumer =
                new TransactionDeletedConsumer(json, fixture.candidates());
        assertThatThrownBy(() -> consumer.onMessage("not-json"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid transaction deletion payload");
    }

    private String confirmAfterBarrier(Fixture fixture, CountDownLatch ready, CountDownLatch start)
            throws Exception {
        ready.countDown();
        start.await();
        return inTransaction(
                () ->
                        fixture
                                .candidates()
                                .confirm(
                                        fixture.userId(),
                                        fixture.candidateId(),
                                        0,
                                        update(fixture.accountId(), fixture.categoryId()))
                                .status());
    }

    private String resultOf(Future<String> future) {
        try {
            return future.get();
        } catch (Exception exception) {
            Throwable cause = exception.getCause();
            return cause instanceof MailImportCandidateVersionConflictException
                    ? "VERSION_CONFLICT"
                    : "FAILED";
        }
    }

    private Fixture fixture() {
        UUID userId = createUser();
        AccountEntity account = createAccount(userId, "JPY", new BigDecimal("10000"));
        CategoryEntity category = createCategory(userId, "EXPENSE");
        MailImportCandidateEntity candidate = createCandidate(userId);
        TransactionCommandService ledger = canonicalService(new OutboxTransactionEvents(outbox, json));
        MailCandidateCommandService candidateService =
                new MailCandidateCommandService(
                        new JpaMailCandidateRepository(entityManager, candidates),
                        ledger,
                        ledger,
                        transactionManager);
        return new Fixture(
                userId, account.getId(), category.getId(), candidate.getId(), candidateService, ledger);
    }

    private TransactionCommandService canonicalService(TransactionEvents deletionOutbox) {
        JpaTransactionRepository canonicalPort =
                new JpaTransactionRepository(entityManager, transactions, accounts, categories);
        return new TransactionCommandService(
                new JpaAccountRepository(entityManager, accounts),
                new JpaCategoryRepository(categories),
                new JpaTransactionWriteFactRepository(entityManager),
                canonicalPort,
                new JpaTransactionSourceRepository(transactions, sourceMetadata),
                new JpaAccountBalanceUpdater(accounts),
                new JpaTransactionCommandLog(commands),
                deletionOutbox,
                java.time.Clock.systemUTC(),
                new UuidGenerator());
    }

    private UUID createUser() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setName("Task 8");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    private AccountEntity createAccount(UUID userId, String currency, BigDecimal balance) {
        AccountEntity account = new AccountEntity();
        account.setUserId(userId);
        account.setName("Wallet");
        account.setType("cash");
        account.setCurrency(currency);
        account.setStartingBalance(balance);
        account.setCurrentBalance(balance);
        account.setCreatedAt(NOW);
        account.setUpdatedAt(NOW);
        return accounts.saveAndFlush(account);
    }

    private CategoryEntity createCategory(UUID userId, String type) {
        CategoryEntity category = new CategoryEntity();
        category.setUserId(userId);
        category.setName("Shopping");
        category.setType(type);
        category.setSortOrder(1);
        category.setCreatedAt(NOW);
        category.setUpdatedAt(NOW);
        return categories.saveAndFlush(category);
    }

    private MailImportCandidateEntity createCandidate(UUID userId) {
        MailImportCandidateEntity candidate = new MailImportCandidateEntity();
        candidate.setId(UUID.randomUUID());
        candidate.setUserId(userId);
        candidate.setSourceMessageFingerprint("f".repeat(64));
        candidate.setProvider("MERCARI");
        candidate.setProviderMessageType("PURCHASE");
        candidate.setProviderTransactionId("provider-transaction");
        candidate.setAmount(new BigDecimal("1200"));
        candidate.setCurrency("JPY");
        candidate.setOccurredAt(NOW);
        candidate.setTransactionDate(LocalDate.of(2026, 8, 9));
        candidate.setMerchant("Mercari");
        candidate.setFundingBreakdownJson("{}");
        candidate.setPostingStatus("posted");
        candidate.setStatus("PENDING_REVIEW");
        candidate.setConfirmationGeneration(1);
        candidate.setCreatedAt(NOW);
        candidate.setUpdatedAt(NOW);
        return candidates.saveAndFlush(candidate);
    }

    private CandidateReviewUpdate update(UUID accountId, UUID categoryId) {
        return new CandidateReviewUpdate(
                new BigDecimal("1200"),
                LocalDate.of(2026, 8, 9),
                "Mercari",
                accountId,
                categoryId,
                "reviewed");
    }

    private void assertCandidateReviewIsUnchanged(UUID candidateId) {
        entityManager.clear();
        MailImportCandidateEntity candidate = candidates.findById(candidateId).orElseThrow();
        assertThat(candidate.getVersion()).isZero();
        assertThat(candidate.getAccountId()).isNull();
        assertThat(candidate.getCategoryId()).isNull();
        assertThat(candidate.getNote()).isNull();
        assertThat(candidate.getAmount()).isEqualByComparingTo("1200");
    }

    private RecordImportedTransactionCommand transactionCommand(Fixture fixture) {
        return new RecordImportedTransactionCommand(
                fixture.userId(),
                fixture.accountId(),
                fixture.categoryId(),
                TransactionType.EXPENSE,
                new Money(new BigDecimal("1200"), kakeibo.sharedkernel.domain.Currency.JPY),
                LocalDate.of(2026, 8, 9),
                "Mercari",
                "reviewed",
                PostingStatus.POSTED,
                true,
                "manual-task8",
                NOW,
                null);
    }

    /**
     * Runs {@code work} inside a {@link TransactionTemplate} transaction, propagating runtime
     * exceptions unchanged and wrapping checked exceptions in {@link RuntimeException}.
     */
    private <T> T inTransaction(java.util.concurrent.Callable<T> work) {
        return new TransactionTemplate(transactionManager)
                .execute(
                        status -> {
                            try {
                                return work.call();
                            } catch (RuntimeException exception) {
                                throw exception;
                            } catch (Exception exception) {
                                throw new RuntimeException(exception);
                            }
                        });
    }

    private record Fixture(
            UUID userId,
            UUID accountId,
            UUID categoryId,
            UUID candidateId,
            MailCandidateCommandService candidates,
            TransactionCommandService ledger) {}

    @TestConfiguration
    static class JsonConfiguration {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
