package kakeibo.contexts.ledger.transaction.infrastructure.persistence;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.ledger.account.application.AccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountBalanceUpdater;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandLog;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.application.TransactionEvents;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.TransactionRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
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

/** Proves final import validation bypasses an advisory entity cached by the outer transaction. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
class ImportedTransactionFreshFactPersistenceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-12T00:00:00Z");

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_statement_fresh_facts")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private UserJpaRepository users;
    @Autowired private AccountJpaRepository accounts;
    @Autowired private CategoryJpaRepository categories;
    @Autowired private TransactionJpaRepository transactionRows;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rejectsCurrencyChangedAfterAdvisoryReadWithinTheOuterTransaction() {
        Fixture fixture = inTransaction(this::createFixture);
        TransactionRepository transactions = mock(TransactionRepository.class);
        TransactionCommandService ledger = service(transactions);

        assertThatThrownBy(
                        () ->
                                inTransaction(
                                        () -> {
                                            ledger.resolve(fixture.userId(), fixture.accountId(), fixture.categoryId());
                                            CompletableFuture.runAsync(
                                                            () ->
                                                                    inTransaction(
                                                                            () -> {
                                                                                AccountEntity changed =
                                                                                        loadAccount(
                                                                                                fixture.accountId());
                                                                                changed.setCurrency("USD");
                                                                                accounts.saveAndFlush(changed);
                                                                                return null;
                                                                            }))
                                                    .join();
                                            ledger.recordImportedTransaction(command(fixture));
                                            return null;
                                        }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account currency must match transaction currency");
        verify(transactions, never()).save(any(Transaction.class));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void importedWriteRefreshesManagedAccountBeforeApplyingBalanceImpact() {
        Fixture fixture = inTransaction(this::createFixture);
        TransactionCommandService ledger = realService();

        inTransaction(
                () -> {
                    ledger.resolve(fixture.userId(), fixture.accountId(), fixture.categoryId());
                    CompletableFuture.runAsync(
                                    () ->
                                            inTransaction(
                                                    () -> {
                                                        AccountEntity changed =
                                                                accounts.findById(fixture.accountId()).orElseThrow();
                                                        changed.setCurrentBalance(new BigDecimal("5000"));
                                                        accounts.saveAndFlush(changed);
                                                        return null;
                                                    }))
                            .join();

                    ledger.recordImportedTransaction(command(fixture));
                    return null;
                });

        AccountEntity account = accounts.findById(fixture.accountId()).orElseThrow();
        assertThat(account.getCurrentBalance()).isEqualByComparingTo("3800");
    }

    /** Builds the Ledger boundary with real relationship reads and mocked post-validation effects. */
    private TransactionCommandService service(TransactionRepository transactions) {
        return new TransactionCommandService(
                new JpaAccountRepository(entityManager, accounts),
                new JpaCategoryRepository(categories),
                new JpaTransactionWriteFactRepository(entityManager),
                transactions,
                mock(TransactionSourceRepository.class),
                mock(AccountBalanceUpdater.class),
                mock(TransactionCommandLog.class),
                mock(TransactionEvents.class),
                Clock.systemUTC(),
                new UuidGenerator());
    }

    /** Builds the complete imported-write path, including the real transaction and balance stores. */
    private TransactionCommandService realService() {
        return new TransactionCommandService(
                new JpaAccountRepository(entityManager, accounts),
                new JpaCategoryRepository(categories),
                new JpaTransactionWriteFactRepository(entityManager),
                new JpaTransactionRepository(entityManager, transactionRows, accounts, categories),
                mock(TransactionSourceRepository.class),
                new JpaAccountBalanceUpdater(accounts),
                mock(TransactionCommandLog.class),
                mock(TransactionEvents.class),
                Clock.systemUTC(),
                new UuidGenerator());
    }

    /** Inserts one owned JPY expense target before the stale-snapshot scenario starts. */
    private Fixture createFixture() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setName("Statement import");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        UUID userId = users.saveAndFlush(user).getId();

        AccountEntity account = new AccountEntity();
        account.setUserId(userId);
        account.setName("Suica");
        account.setType("CASH");
        account.setCurrency("JPY");
        account.setStartingBalance(BigDecimal.ZERO);
        account.setCurrentBalance(BigDecimal.ZERO);
        account.setCreatedAt(NOW);
        account.setUpdatedAt(NOW);
        UUID accountId = accounts.saveAndFlush(account).getId();

        CategoryEntity category = new CategoryEntity();
        category.setUserId(userId);
        category.setName("Transport");
        category.setType("EXPENSE");
        category.setSortOrder(0);
        category.setCreatedAt(NOW);
        category.setUpdatedAt(NOW);
        UUID categoryId = categories.saveAndFlush(category).getId();
        return new Fixture(userId, accountId, categoryId);
    }

    /**
     * Creates the JPY expense that must be rejected after the separately committed currency change.
     */
    private RecordImportedTransactionCommand command(Fixture fixture) {
        return new RecordImportedTransactionCommand(
                fixture.userId(),
                fixture.accountId(),
                fixture.categoryId(),
                TransactionType.EXPENSE,
                new Money(new BigDecimal("1200"), Currency.JPY),
                LocalDate.of(2026, 8, 12),
                "Transit",
                null,
                PostingStatus.POSTED,
                false,
                null,
                NOW,
                null);
    }

    /** Executes work in one committed transaction on the calling thread. */
    private <T> T inTransaction(Callable<T> work) {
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

    private AccountEntity loadAccount(UUID accountId) {
        return accounts.findById(accountId).orElseThrow();
    }

    private record Fixture(UUID userId, UUID accountId, UUID categoryId) {}
}
