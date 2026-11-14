package kakeibo.contexts.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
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

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AccountDeletionPersistenceTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired AccountJpaRepository accounts;
    @Autowired UserJpaRepository users;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired jakarta.persistence.EntityManager entityManager;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository
            transactions;

    @Test
    void staleArchiveCannotOverwriteACommittedBalanceChange() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        UUID id =
                tx.execute(
                        status -> {
                            UserEntity user = new UserEntity();
                            user.setEmail(UUID.randomUUID() + "@example.test");
                            user.setPasswordHash("test");
                            user.setCreatedAt(OffsetDateTime.now());
                            user.setUpdatedAt(OffsetDateTime.now());
                            users.saveAndFlush(user);
                            AccountEntity account = new AccountEntity();
                            account.setUserId(user.getId());
                            account.setName("Wallet");
                            account.setType("cash");
                            account.setCurrency("JPY");
                            account.setStartingBalance(new BigDecimal("100"));
                            account.setCurrentBalance(new BigDecimal("100"));
                            account.setCreatedAt(OffsetDateTime.now());
                            account.setUpdatedAt(OffsetDateTime.now());
                            return accounts.saveAndFlush(account).getId();
                        });
        AccountEntity stale = tx.execute(status -> accounts.findById(id).orElseThrow());
        tx.executeWithoutResult(
                status -> {
                    AccountEntity current = accounts.findById(id).orElseThrow();
                    current.setCurrentBalance(new BigDecimal("110"));
                    accounts.saveAndFlush(current);
                });
        stale.setArchivedAt(OffsetDateTime.now());
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> accounts.saveAndFlush(stale)))
                .isInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);
        assertThat(accounts.findById(id).orElseThrow().getCurrentBalance()).isEqualByComparingTo("110");
        assertThat(accounts.findById(id).orElseThrow().getArchivedAt()).isNull();
    }

    @Test
    void counterpartAndSameCountTransactionEditsInvalidatePreview() {
        UUID user = UUID.randomUUID(), target = UUID.randomUUID(), peer = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        jdbc.update(
                "insert into users(id,email,password_hash,role,base_currency,created_at,updated_at) values (?,?,'test','USER','JPY',now(),now())",
                user,
                user + "@example.test");
        for (UUID id : java.util.List.of(target, peer)) {
            jdbc.update(
                    "insert into accounts(id,user_id,name,type,currency,starting_balance,current_balance,created_at,updated_at) values (?,?,'Wallet','cash','JPY',0,100,now(),now())",
                    id,
                    user);
        }
        jdbc.update(
                "insert into transactions(id,user_id,account_id,to_account_id,type,amount,currency,txn_date,posting_status,created_at,updated_at) values (?,?,?,?,'transfer',100,'JPY',current_date,'posted',now(),now())",
                transactionId,
                user,
                target,
                peer);
        var provider =
                new kakeibo.contexts.ledger.account.infrastructure.persistence
                        .JpaAccountDeletionFactsProvider(entityManager);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        String initial = tx.execute(status -> provider.getFacts(user, target).stateRevision());
        jdbc.update("update accounts set current_balance = 150 where id = ?", peer);
        String afterBalance = tx.execute(status -> provider.getFacts(user, target).stateRevision());
        assertThat(afterBalance).isNotEqualTo(initial);
        jdbc.update(
                "update transactions set note = 'Changed without count or timestamp drift' where id = ?",
                transactionId);
        String afterNote = tx.execute(status -> provider.getFacts(user, target).stateRevision());
        assertThat(afterNote).isNotEqualTo(afterBalance);
    }

    @Test
    void receiptCollisionCannotReplaceAnotherUsersCompletedOperation() {
        UUID owner = UUID.randomUUID(), attacker = UUID.randomUUID(), operation = UUID.randomUUID();
        for (UUID user : java.util.List.of(owner, attacker)) {
            jdbc.update(
                    "insert into users(id,email,password_hash,role,base_currency,created_at,updated_at) values (?,?,'test','USER','JPY',now(),now())",
                    user,
                    user + "@example.test");
        }
        var repository =
                new kakeibo.contexts.ledger.account.infrastructure.persistence
                        .JpaAccountDeletionOperationRepository(
                        operationRows, new tools.jackson.databind.ObjectMapper());
        String transferPolicy = "NONE";
        int directPurgedCount = 0;
        int transferUnlinkedCount = 0;
        int recurringRulesUpdatedCount = 0;
        var result =
                new kakeibo.contexts.ledger.account.application.AccountDeletionOperationResult(
                        operation,
                        UUID.randomUUID(),
                        transferPolicy,
                        directPurgedCount,
                        transferUnlinkedCount,
                        recurringRulesUpdatedCount,
                        java.util.List.of(),
                        OffsetDateTime.now());
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(
                status ->
                        repository.save(
                                operation,
                                owner,
                                result.accountId(),
                                "original",
                                "hash",
                                "preview",
                                "NONE",
                                null,
                                null,
                                OffsetDateTime.now(),
                                result));
        assertThatThrownBy(
                        () ->
                                tx.executeWithoutResult(
                                        status ->
                                                repository.save(
                                                        operation,
                                                        attacker,
                                                        result.accountId(),
                                                        "collision",
                                                        "hash",
                                                        "preview",
                                                        "NONE",
                                                        null,
                                                        null,
                                                        OffsetDateTime.now(),
                                                        result)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(operationRows.findById(operation).orElseThrow().getUserId()).isEqualTo(owner);
        assertThat(operationRows.findById(operation).orElseThrow().getIdempotencyKey())
                .isEqualTo("original");
    }

    @Autowired
    kakeibo.contexts.ledger.account.infrastructure.persistence.AccountDeletionOperationJpaRepository
            operationRows;

    @Test
    void mailRecoverySurvivesHardPurgeAndIgnoresPreservedTransfers() {
        UUID user = UUID.randomUUID(), target = UUID.randomUUID(), peer = UUID.randomUUID();
        UUID direct = UUID.randomUUID(), transfer = UUID.randomUUID();
        jdbc.update(
                "insert into users(id,email,password_hash,role,base_currency,created_at,updated_at) values (?,?,'test','USER','JPY',now(),now())",
                user,
                user + "@example.test");
        for (UUID id : java.util.List.of(target, peer)) {
            jdbc.update(
                    "insert into accounts(id,user_id,name,type,currency,starting_balance,current_balance,created_at,updated_at) values (?,?,'Wallet','cash','JPY',0,100,now(),now())",
                    id,
                    user);
        }
        jdbc.update(
                "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status,created_at,updated_at) values (?,?,?,'expense',100,'JPY',current_date,'posted',now(),now())",
                direct,
                user,
                target);
        jdbc.update(
                "insert into transactions(id,user_id,account_id,to_account_id,type,amount,currency,txn_date,posting_status,created_at,updated_at) values (?,?,?,?,'transfer',100,'JPY',current_date,'posted',now(),now())",
                transfer,
                user,
                target,
                peer);
        for (UUID transaction : java.util.List.of(direct, transfer)) {
            jdbc.update(
                    "insert into mail_import_candidates(id,user_id,source_message_fingerprint,provider,provider_message_type,provider_transaction_id,amount,currency,occurred_at,transaction_date,merchant,posting_status,status,active_transaction_id,created_at,updated_at) values (?,?,?,'test','test',?,100,'JPY',now(),current_date,'Shop','posted','CONFIRMED',?,now(),now())",
                    UUID.randomUUID(),
                    user,
                    "a".repeat(64),
                    transaction.toString(),
                    transaction);
        }
        var preparation =
                new kakeibo.contexts.imports.mail.infrastructure.persistence.AccountDeletionMailPreparation(
                        entityManager);
        boolean forcePurge = true;
        boolean deleteRelated = false;
        var event =
                new kakeibo.contexts.ledger.account.application.AccountTransactionsPurging(
                        user, target, forcePurge, deleteRelated, OffsetDateTime.now());
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            preparation.prepare(event);
                            preparation.prepare(event);
                            jdbc.update("delete from transactions where id = ?", direct);
                        });
        var recovered =
                jdbc.queryForMap(
                        "select status,defer_reason,active_transaction_id,confirmation_generation from mail_import_candidates where user_id = ? and provider_transaction_id = ?",
                        user,
                        direct.toString());
        assertThat(recovered.get("status")).isEqualTo("DEFERRED");
        assertThat(recovered.get("defer_reason")).isEqualTo("SOURCE_TRANSACTION_DELETED");
        assertThat(recovered.get("active_transaction_id")).isNull();
        assertThat(recovered.get("confirmation_generation")).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "select status from mail_import_candidates where user_id = ? and active_transaction_id = ?",
                                String.class,
                                user,
                                transfer))
                .isEqualTo("CONFIRMED");
    }

    @Test
    void safeDeletionWithDirectTransactionsSucceedsWithoutTransientPropertyException() {
        UUID user = UUID.randomUUID(), target = UUID.randomUUID();
        UUID direct = UUID.randomUUID();
        jdbc.update(
                "insert into users(id,email,password_hash,role,base_currency,created_at,updated_at) values (?,?,'test','USER','JPY',now(),now())",
                user,
                user + "@example.test");
        jdbc.update(
                "insert into accounts(id,user_id,name,type,currency,starting_balance,current_balance,created_at,updated_at) values (?,?,'Wallet','cash','JPY',0,100,now(),now())",
                target,
                user);
        jdbc.update(
                "insert into transactions(id,user_id,account_id,type,amount,currency,txn_date,posting_status,created_at,updated_at) values (?,?,?,'expense',100,'JPY',current_date,'posted',now(),now())",
                direct,
                user,
                target);

        var usage =
                new kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountUsage(
                        transactions, accounts, null);
        var accountRepo =
                new kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository(
                        entityManager, accounts);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(
                status -> deleteTargetWithPreloadedPersistenceContext(usage, accountRepo, user, target));

        assertThat(accounts.findById(target)).isEmpty();
        assertThat(transactions.findById(direct)).isEmpty();
    }

    private void deleteTargetWithPreloadedPersistenceContext(
            kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountUsage usage,
            kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountRepository accountRepo,
            UUID user,
            UUID target) {
        // Step 1: Pre-load target account into persistence context
        accounts.findById(target).orElseThrow();
        // Step 2: Process safe deletion transactions (which purges direct transactions via bulk JPQL)
        usage.processSafeDeletionTransactions(
                user, target, "Wallet", "NONE", UUID.randomUUID(), OffsetDateTime.now());
        // Step 3: Delete owned account
        accountRepo.deleteOwned(user, target);
        // Step 4: Verify flush does not throw TransientPropertyValueException due to stale L1 cache
        entityManager.flush();
    }
}
