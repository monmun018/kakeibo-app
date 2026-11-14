package kakeibo.contexts.ledger.transaction.infrastructure.persistence;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.Callable;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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

/**
 * Persistence integration test verifying the case-insensitive free-text search predicate across
 * transaction notes and counterparty names on real PostgreSQL.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
class JpaTransactionRepositorySearchPersistenceTest {

    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 26, 12, 0, 0, 0, ZoneOffset.UTC);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_txn_search_test")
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
    @Autowired private TransactionJpaRepository transactions;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Should match note case-insensitively")
    void matchesNoteCaseInsensitively() {
        Fixture fixture = inTransaction(this::createFixture);
        inTransaction(
                () -> {
                    createTransaction(
                            fixture.userId(),
                            fixture.account(),
                            fixture.category(),
                            "expense",
                            new BigDecimal("450"),
                            "JPY",
                            LocalDate.of(2026, 8, 20),
                            "FamilyMart",
                            "Morning Coffee & snack");
                    return null;
                });

        Page<TransactionEntity> results =
                transactions.searchByUserWithFilters(
                        fixture.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "cOfFeE",
                        PageRequest.of(0, 20));

        assertThat(results.getContent()).hasSize(1);
        assertThat(results.getContent().getFirst().getNote()).isEqualTo("Morning Coffee & snack");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Should match counterparty name case-insensitively")
    void matchesCounterpartyNameCaseInsensitively() {
        Fixture fixture = inTransaction(this::createFixture);
        inTransaction(
                () -> {
                    createTransaction(
                            fixture.userId(),
                            fixture.account(),
                            fixture.category(),
                            "expense",
                            new BigDecimal("600"),
                            "JPY",
                            LocalDate.of(2026, 8, 21),
                            "STARBUCKS Tokyo Station",
                            "Latte");
                    return null;
                });

        Page<TransactionEntity> results =
                transactions.searchByUserWithFilters(
                        fixture.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "starbucks",
                        PageRequest.of(0, 20));

        assertThat(results.getContent()).hasSize(1);
        assertThat(results.getContent().getFirst().getCounterpartyName())
                .isEqualTo("STARBUCKS Tokyo Station");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Should return all active transactions when query is null or empty")
    void blankOrNullQueryReturnsSameRowsAsNoQuery() {
        Fixture fixture = inTransaction(this::createFixture);
        inTransaction(
                () -> {
                    createTransaction(
                            fixture.userId(),
                            fixture.account(),
                            fixture.category(),
                            "expense",
                            new BigDecimal("100"),
                            "JPY",
                            LocalDate.of(2026, 8, 10),
                            "Shop A",
                            "Item A");
                    createTransaction(
                            fixture.userId(),
                            fixture.account(),
                            fixture.category(),
                            "expense",
                            new BigDecimal("200"),
                            "JPY",
                            LocalDate.of(2026, 8, 11),
                            "Shop B",
                            "Item B");
                    return null;
                });

        Page<TransactionEntity> nullQueryResults =
                transactions.searchByUserWithFilters(
                        fixture.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        null,
                        PageRequest.of(0, 20));

        Page<TransactionEntity> emptyQueryResults =
                transactions.searchByUserWithFilters(
                        fixture.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "",
                        PageRequest.of(0, 20));

        assertThat(nullQueryResults.getTotalElements()).isEqualTo(2);
        assertThat(emptyQueryResults.getTotalElements()).isEqualTo(2);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Should return zero rows when query does not match any transaction")
    void nonMatchingQueryReturnsZeroRows() {
        Fixture fixture = inTransaction(this::createFixture);
        inTransaction(
                () -> {
                    createTransaction(
                            fixture.userId(),
                            fixture.account(),
                            fixture.category(),
                            "expense",
                            new BigDecimal("300"),
                            "JPY",
                            LocalDate.of(2026, 8, 12),
                            "Supermarket",
                            "Groceries");
                    return null;
                });

        Page<TransactionEntity> results =
                transactions.searchByUserWithFilters(
                        fixture.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "nonexistent-term-xyz",
                        PageRequest.of(0, 20));

        assertThat(results.getContent()).isEmpty();
        assertThat(results.getTotalElements()).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Should never return another user's transactions matching query")
    void queryNeverReturnsAnotherUsersTransaction() {
        Fixture user1 = inTransaction(this::createFixture);
        Fixture user2 = inTransaction(this::createFixture);

        inTransaction(
                () -> {
                    // User 1 has unrelated transaction
                    createTransaction(
                            user1.userId(),
                            user1.account(),
                            user1.category(),
                            "expense",
                            new BigDecimal("500"),
                            "JPY",
                            LocalDate.of(2026, 8, 15),
                            "Tea Shop",
                            "Green tea");
                    // User 2 has transaction matching "coffee"
                    createTransaction(
                            user2.userId(),
                            user2.account(),
                            user2.category(),
                            "expense",
                            new BigDecimal("700"),
                            "JPY",
                            LocalDate.of(2026, 8, 15),
                            "Coffee Shop",
                            "Special coffee");
                    return null;
                });

        // User 1 searches for "coffee" -> must return 0 rows
        Page<TransactionEntity> user1Results =
                transactions.searchByUserWithFilters(
                        user1.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "coffee",
                        PageRequest.of(0, 20));

        assertThat(user1Results.getContent()).isEmpty();
        assertThat(user1Results.getTotalElements()).isZero();

        // User 2 searches for "coffee" -> must return 1 row
        Page<TransactionEntity> user2Results =
                transactions.searchByUserWithFilters(
                        user2.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "coffee",
                        PageRequest.of(0, 20));

        assertThat(user2Results.getContent()).hasSize(1);
        assertThat(user2Results.getContent().getFirst().getUserId()).isEqualTo(user2.userId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Should exclude soft-deleted transactions matching query")
    void softDeletedTransactionIsExcluded() {
        Fixture fixture = inTransaction(this::createFixture);
        inTransaction(
                () -> {
                    TransactionEntity tx =
                            createTransaction(
                                    fixture.userId(),
                                    fixture.account(),
                                    fixture.category(),
                                    "expense",
                                    new BigDecimal("800"),
                                    "JPY",
                                    LocalDate.of(2026, 8, 18),
                                    "Roaster",
                                    "Coffee beans");
                    tx.setDeletedAt(NOW);
                    transactions.saveAndFlush(tx);
                    return null;
                });

        Page<TransactionEntity> results =
                transactions.searchByUserWithFilters(
                        fixture.userId(),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31),
                        null,
                        null,
                        null,
                        "coffee",
                        PageRequest.of(0, 20));

        assertThat(results.getContent()).isEmpty();
        assertThat(results.getTotalElements()).isZero();
    }

    private Fixture createFixture() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setName("Search Test User");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        UserEntity savedUser = users.saveAndFlush(user);

        AccountEntity account = new AccountEntity();
        account.setUserId(savedUser.getId());
        account.setName("Cash Wallet");
        account.setType("cash");
        account.setCurrency("JPY");
        account.setStartingBalance(BigDecimal.ZERO);
        account.setCurrentBalance(BigDecimal.ZERO);
        account.setCreatedAt(NOW);
        account.setUpdatedAt(NOW);
        AccountEntity savedAccount = accounts.saveAndFlush(account);

        CategoryEntity category = new CategoryEntity();
        category.setUserId(savedUser.getId());
        category.setName("Food");
        category.setType("EXPENSE");
        category.setSortOrder(1);
        category.setCreatedAt(NOW);
        category.setUpdatedAt(NOW);
        CategoryEntity savedCategory = categories.saveAndFlush(category);

        return new Fixture(savedUser.getId(), savedAccount, savedCategory);
    }

    private TransactionEntity createTransaction(
            UUID userId,
            AccountEntity account,
            CategoryEntity category,
            String type,
            BigDecimal amount,
            String currency,
            LocalDate txnDate,
            String counterparty,
            String note) {
        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.randomUUID());
        tx.setUserId(userId);
        tx.setAccount(account);
        tx.setCategory(category);
        tx.setType(type);
        tx.setAmount(amount);
        tx.setCurrency(currency);
        tx.setTxnDate(txnDate);
        tx.setCounterpartyName(counterparty);
        tx.setNote(note);
        tx.setPostingStatus("posted");
        tx.setCreatedAt(NOW);
        tx.setUpdatedAt(NOW);
        return transactions.saveAndFlush(tx);
    }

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

    private record Fixture(UUID userId, AccountEntity account, CategoryEntity category) {}
}
