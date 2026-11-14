package kakeibo.contexts.imports.mail.application;
import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailFetchResult;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProbeResult;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.infrastructure.messaging.OutboxMailCandidateEvents;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailCandidateRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailRunItemRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailRunRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailCandidateJpaRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailConnectionJpaRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportCandidateEntity;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportConnectionEntity;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportRunEntity;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailRunItemJpaRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailRunJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionEvents;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionCommandLog;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionWriteFactRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionCommandRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataRepository;
import kakeibo.platform.config.MailImportProperties;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/**
 * Proves Mail Import's persistence fences across a crashed lease, overlapping provider delivery,
 * and competing real candidate confirmation transactions.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Import({
    JpaMailRunRepository.class,
    JpaMailRunItemRepository.class,
    OutboxMailCandidateEvents.class,
    UuidGenerator.class,
    MailImportEndToEndIntegrationTest.JsonConfiguration.class
})
class MailImportEndToEndIntegrationTest {
    private static final String FIXTURE_IMPORT_ID = "23456723456723456723";
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 9, 12, 0, 0, 0, ZoneOffset.UTC);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_mail_import_task11")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @Autowired private JpaMailRunRepository runs;
    @Autowired private JpaMailRunItemRepository items;
    @Autowired private UserJpaRepository users;
    @Autowired private MailConnectionJpaRepository connections;
    @Autowired private MailRunJpaRepository runRepository;
    @Autowired private MailRunItemJpaRepository runItems;
    @Autowired private MailCandidateJpaRepository candidates;
    @Autowired private AccountJpaRepository accounts;
    @Autowired private CategoryJpaRepository categories;
    @Autowired private TransactionJpaRepository transactions;
    @Autowired private TransactionCommandRepository commands;
    @Autowired private TransactionSourceMetadataRepository sourceMetadata;
    @Autowired private OutboxEventRepository outbox;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ObjectMapper json;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void crashedLeaseTakeoverAndOverlappingRedeliveryConfirmExactlyOneCandidateAndLedgerTransaction()
            throws Exception {
        Fixture fixture = inTransaction(this::fixture);
        UUID crashedWorker = UUID.randomUUID();
        inTransaction(
                () -> {
                    assertThat(runs.claimSlice(fixture.firstRunId(), crashedWorker, NOW, NOW.plusSeconds(75)))
                            .isPresent();
                    return null;
                });

        DeterministicInbox inbox = new DeterministicInbox();
        workerAt(inbox, NOW.plusMinutes(2)).process(fixture.firstRunId());
        inTransaction(
                () -> {
                    MailImportRunEntity overlapping =
                            runRepository.findById(fixture.overlappingRunId()).orElseThrow();
                    overlapping.setStatus("QUEUED");
                    overlapping.setUpdatedAt(NOW.plusMinutes(2));
                    runRepository.saveAndFlush(overlapping);
                    return null;
                });
        workerAt(inbox, NOW.plusMinutes(3)).process(fixture.overlappingRunId());

        CandidateSnapshot afterDelivery = read(() -> candidateSnapshot(fixture.userId()));
        assertThat(afterDelivery.count()).isEqualTo(1);
        assertThat(afterDelivery.status()).isEqualTo("PENDING_REVIEW");
        assertThat(read(() -> runItems.count())).isEqualTo(2L);
        assertThat(read(() -> runRepository.findById(fixture.firstRunId()).orElseThrow().getStatus()))
                .isEqualTo("SUCCEEDED");
        assertThat(
                        read(
                                () -> runRepository.findById(fixture.overlappingRunId()).orElseThrow().getStatus()))
                .isEqualTo("SUCCEEDED");
        long candidateOutboxCount = read(() -> countCandidateEvents(afterDelivery.candidateId()));
        assertThat(candidateOutboxCount).isEqualTo(1L);

        CandidateReviewUpdate review =
                new CandidateReviewUpdate(
                        new BigDecimal("1200"),
                        LocalDate.of(2026, 8, 9),
                        "Mercari",
                        fixture.accountId(),
                        fixture.categoryId(),
                        "reviewed from mail");
        MailCandidateCommandService service = candidateService();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            List<Future<String>> results =
                    List.of(
                            executor.submit(
                                    () ->
                                            confirmAfterBarrier(
                                                    service,
                                                    fixture.userId(),
                                                    afterDelivery.candidateId(),
                                                    review,
                                                    ready,
                                                    start)),
                            executor.submit(
                                    () ->
                                            confirmAfterBarrier(
                                                    service,
                                                    fixture.userId(),
                                                    afterDelivery.candidateId(),
                                                    review,
                                                    ready,
                                                    start)));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(results.stream().map(this::resultOf).toList())
                    .containsExactlyInAnyOrder("CONFIRMED", "VERSION_CONFLICT");
        }

        ConfirmationSnapshot confirmed =
                read(() -> confirmationSnapshot(fixture, afterDelivery.candidateId()));
        assertThat(confirmed.candidateStatus()).isEqualTo("CONFIRMED");
        assertThat(confirmed.candidateVersion()).isEqualTo(1);
        assertThat(confirmed.transactionCount()).isEqualTo(1);
        assertThat(confirmed.idempotencyRowCount()).isEqualTo(1);
        assertThat(confirmed.sourceMetadataCount()).isEqualTo(1);
        assertThat(confirmed.currentBalance()).isEqualByComparingTo("8800");
    }

    private MailImportRunProcessor workerAt(EmailInboxPort inbox, OffsetDateTime now) {
        MailImportProperties properties = new MailImportProperties();
        properties.setMailboxAddress("mail-import@example.invalid");
        return new MailImportRunProcessor(
                runs,
                items,
                inbox,
                new MailMessageProcessor(List.of(new FakeProvider())),
                new SimpleMeterRegistry(),
                Clock.fixed(now.toInstant(), ZoneOffset.UTC),
                properties);
    }

    /**
     * Synchronizes concurrent test workers on {@code ready}/{@code start} latches before executing
     * candidate confirmation inside a fresh transaction, restoring the interrupt flag on interruption.
     */
    private String confirmAfterBarrier(
            MailCandidateCommandService service,
            UUID userId,
            UUID candidateId,
            CandidateReviewUpdate review,
            CountDownLatch ready,
            CountDownLatch start) {
        ready.countDown();
        try {
            start.await();
            return inTransaction(() -> service.confirm(userId, candidateId, 0, review).status());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }

    private String resultOf(Future<String> future) {
        try {
            return future.get();
        } catch (Exception exception) {
            return exception.getCause() instanceof MailImportCandidateVersionConflictException
                    ? "VERSION_CONFLICT"
                    : "FAILED";
        }
    }

    private Fixture fixture() {
        UUID userId = createUser();
        AccountEntity account = createAccount(userId);
        CategoryEntity category = createExpenseCategory(userId);
        UUID connectionId = connection(userId);
        return new Fixture(
                userId,
                account.getId(),
                category.getId(),
                run(userId, connectionId, NOW.minusDays(14), NOW, "RUNNING", NOW.minusSeconds(1)),
                run(userId, connectionId, NOW.minusDays(13), NOW.minusMinutes(1), "TIMED_OUT", null));
    }

    private UUID createUser() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.invalid");
        user.setName("Task 11");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    private AccountEntity createAccount(UUID userId) {
        AccountEntity account = new AccountEntity();
        account.setUserId(userId);
        account.setName("Wallet");
        account.setType("cash");
        account.setCurrency("JPY");
        account.setStartingBalance(new BigDecimal("10000"));
        account.setCurrentBalance(new BigDecimal("10000"));
        account.setCreatedAt(NOW);
        account.setUpdatedAt(NOW);
        return accounts.saveAndFlush(account);
    }

    private CategoryEntity createExpenseCategory(UUID userId) {
        CategoryEntity category = new CategoryEntity();
        category.setUserId(userId);
        category.setName("Shopping");
        category.setType("EXPENSE");
        category.setSortOrder(1);
        category.setCreatedAt(NOW);
        category.setUpdatedAt(NOW);
        return categories.saveAndFlush(category);
    }

    private UUID connection(UUID userId) {
        MailImportConnectionEntity connection = new MailImportConnectionEntity();
        connection.setId(UUID.randomUUID());
        connection.setUserId(userId);
        connection.setImportId(fixtureImportId());
        connection.setStatus("READY");
        connection.setCreatedAt(NOW);
        return connections.saveAndFlush(connection).getId();
    }

    private UUID run(
            UUID userId,
            UUID connectionId,
            OffsetDateTime receivedAfter,
            OffsetDateTime receivedBefore,
            String status,
            OffsetDateTime leaseUntil) {
        MailImportRunEntity run = new MailImportRunEntity();
        run.setId(UUID.randomUUID());
        run.setUserId(userId);
        run.setConnectionId(connectionId);
        run.setRange("2w");
        run.setStatus(status);
        run.setReceivedAfter(receivedAfter);
        run.setReceivedBefore(receivedBefore);
        run.setAttemptCount(0);
        run.setFailureClass("NONE");
        if (leaseUntil != null) {
            run.setLeaseOwner(UUID.randomUUID());
            run.setLeaseUntil(leaseUntil);
        }
        run.setLeaseGeneration(0);
        run.setDeadlineAt(NOW.plusMinutes(10));
        run.setCreatedAt(NOW);
        run.setUpdatedAt(NOW);
        return runRepository.saveAndFlush(run).getId();
    }

    private MailCandidateCommandService candidateService() {
        TransactionEvents noOpEvents =
                new TransactionEvents() {
                    @Override
                    public void append(
                            TransactionDeletedV1 event) {}

                    @Override
                    public void append(
                            TransactionBudgetImpactChangedV1
                                    event) {}
                };
        TransactionCommandService ledger =
                new TransactionCommandService(
                        new JpaAccountRepository(entityManager, accounts),
                        new JpaCategoryRepository(categories),
                        new JpaTransactionWriteFactRepository(entityManager),
                        new JpaTransactionRepository(entityManager, transactions, accounts, categories),
                        new JpaTransactionSourceRepository(transactions, sourceMetadata),
                        new JpaAccountBalanceUpdater(accounts),
                        new JpaTransactionCommandLog(commands),
                        noOpEvents,
                        Clock.systemUTC(),
                        new UuidGenerator());
        return new MailCandidateCommandService(
                new JpaMailCandidateRepository(entityManager, candidates),
                ledger,
                ledger,
                transactionManager);
    }

    private CandidateSnapshot candidateSnapshot(UUID userId) {
        List<MailImportCandidateEntity> rows =
                candidates.findAll().stream()
                        .filter(candidate -> candidate.getUserId().equals(userId))
                        .toList();
        assertThat(rows).hasSize(1);
        return new CandidateSnapshot(rows.size(), rows.getFirst().getId(), rows.getFirst().getStatus());
    }

    private ConfirmationSnapshot confirmationSnapshot(Fixture fixture, UUID candidateId) {
        MailImportCandidateEntity candidate = candidates.findById(candidateId).orElseThrow();
        String idempotencyKey = "mail-candidate:" + candidateId + ":1";
        List<TransactionEntity> owned = transactions.findByUserId(fixture.userId());
        return new ConfirmationSnapshot(
                candidate.getStatus(),
                candidate.getVersion(),
                owned.size(),
                (int)
                        owned.stream()
                                .filter(transaction -> idempotencyKey.equals(transaction.getIdempotencyKey()))
                                .count(),
                (int)
                        owned.stream()
                                .filter(
                                        transaction ->
                                                sourceMetadata.findByTransactionId(transaction.getId()).isPresent())
                                .count(),
                accounts.findById(fixture.accountId()).orElseThrow().getCurrentBalance());
    }

    private <T> T read(Callable<T> work) {
        return inTransaction(
                () -> {
                    entityManager.clear();
                    return work.call();
                });
    }

    private long countCandidateEvents(UUID candidateId) {
        return outbox.findAll().stream()
                .filter(event -> candidateId.equals(event.getAggregateId()))
                .count();
    }

    /**
     * Executes {@code work} in a {@code REQUIRES_NEW} transaction, propagating runtime exceptions and
     * wrapping checked exceptions in {@link RuntimeException}.
     */
    private <T> T inTransaction(Callable<T> work) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction.execute(
                ignored -> {
                    try {
                        return work.call();
                    } catch (RuntimeException exception) {
                        throw exception;
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                });
    }

    private static String fixtureImportId() {
        assertThat(FIXTURE_IMPORT_ID).hasSize(20).matches("^[A-Z2-7]{20}$");
        return FIXTURE_IMPORT_ID;
    }

    private record Fixture(
            UUID userId, UUID accountId, UUID categoryId, UUID firstRunId, UUID overlappingRunId) {}

    private record CandidateSnapshot(int count, UUID candidateId, String status) {}

    private record ConfirmationSnapshot(
            String candidateStatus,
            long candidateVersion,
            int transactionCount,
            int idempotencyRowCount,
            int sourceMetadataCount,
            BigDecimal currentBalance) {}

    private static final class DeterministicInbox implements EmailInboxPort {
        private final AtomicInteger searches = new AtomicInteger();

        @Override
        public EmailPage search(EmailSearchRequest request) {
            return new EmailPage(List.of("message-" + searches.incrementAndGet()), null);
        }

        @Override
        public List<ExternalEmailMetadata> getMetadataBatch(List<String> ids) {
            return ids.stream().map(this::metadata).toList();
        }

        @Override
        public List<ExternalEmailFetchResult> getRawMessageBatch(List<String> ids) {
            return ids.stream()
                    .map(
                            id ->
                                    new ExternalEmail(
                                            id,
                                            NOW,
                                            List.of(forwardingAddress()),
                                            authentication(),
                                            "f".repeat(63) + id.charAt(id.length() - 1),
                                            "receipt",
                                            "body",
                                            ""))
                    .<ExternalEmailFetchResult>map(email -> email)
                    .toList();
        }

        private ExternalEmailMetadata metadata(String id) {
            return new ExternalEmailMetadata(
                    id, NOW, List.of(forwardingAddress()), 100, authentication());
        }

        private String forwardingAddress() {
            return "mail-import+" + fixtureImportId() + "@example.invalid";
        }

        private HeaderAuthenticationEvidence authentication() {
            return new HeaderAuthenticationEvidence(
                    "no-reply@example.invalid", List.of(), "example.invalid", true, true, true, false);
        }
    }

    private static final class FakeProvider implements MailImportProvider {
        @Override
        public ProviderProbeResult probe(ExternalEmail email) {
            return new ProviderProbeResult("MERCARI", true);
        }

        @Override
        public ProviderProcessingResult process(ExternalEmail email) {
            return new Parsed(
                    "MERCARI",
                    "PURCHASE",
                    "provider-event-1",
                    new BigDecimal("1200"),
                    Currency.getInstance("JPY"),
                    NOW,
                    NOW.toLocalDate(),
                    "Mercari",
                    null,
                    Map.of(),
                    null,
                    "posted");
        }
    }

    @TestConfiguration
    static class JsonConfiguration {
        @Bean
        Clock testClock() {
            return Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
