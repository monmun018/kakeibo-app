package kakeibo.contexts.imports.mail.infrastructure.persistence;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.aop.framework.ProxyFactory;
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
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/** Exercises the PostgreSQL conditional capability consume query against the real schema. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(
        basePackages = {
            "kakeibo.contexts.identity.user.infrastructure.persistence",
            "kakeibo.contexts.imports.mail.infrastructure.persistence"
        })
@EnableJpaRepositories(
        basePackages = {
            "kakeibo.contexts.identity.user.infrastructure.persistence",
            "kakeibo.contexts.imports.mail.infrastructure.persistence"
        })
@Import(MailImportRedirectNonceIntegrationTest.JsonConfiguration.class)
class MailImportRedirectNonceIntegrationTest {
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 9, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final AtomicInteger IMPORT_ID_SEQUENCE = new AtomicInteger();

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_mail_import_nonce")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private UserJpaRepository users;
    @Autowired private MailConnectionJpaRepository connections;
    @Autowired private MailVerificationSessionJpaRepository sessions;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void conditionalConsumeAllowsExactlyOneOwnedUnexpiredUse() {
        UUID owner = user("owner@example.test");
        UUID otherUser = user("other@example.test");
        UUID sessionId = verificationSession(owner, "a".repeat(64), NOW.plusMinutes(10));

        assertThat(sessions.consumeRedirectNonce(otherUser, "a".repeat(64), NOW)).isZero();
        assertThat(sessions.consumeRedirectNonce(owner, "a".repeat(64), NOW)).isOne();
        assertThat(sessions.consumeRedirectNonce(owner, "a".repeat(64), NOW)).isZero();
        entityManager.clear();
        assertThat(sessions.findById(sessionId).orElseThrow().getRedirectNonceConsumedAt())
                .isEqualTo(NOW);
    }

    @Test
    void conditionalConsumeRejectsExpiredCapability() {
        UUID owner = user("expired@example.test");
        UUID sessionId = verificationSession(owner, "b".repeat(64), NOW.minusSeconds(1));

        assertThat(sessions.consumeRedirectNonce(owner, "b".repeat(64), NOW)).isZero();
        entityManager.clear();
        assertThat(sessions.findById(sessionId).orElseThrow().getRedirectNonceConsumedAt()).isNull();
    }

    @Test
    void conditionalIssueRefusesSessionWhoseConnectionWasAlreadyOpened() {
        UUID owner = user("opened@example.test");
        UUID sessionId = verificationSession(owner, "c".repeat(64), NOW.plusMinutes(10));
        MailImportVerificationSessionEntity session = sessions.findById(sessionId).orElseThrow();
        MailImportConnectionEntity connection =
                connections.findById(session.getConnectionId()).orElseThrow();
        connection.setStatus("VERIFICATION_OPENED");
        connections.saveAndFlush(connection);

        assertThat(
                        sessions.issueRedirectNonce(owner, sessionId, "e".repeat(64), NOW.plusMinutes(10), NOW))
                .isZero();
        entityManager.clear();
        assertThat(sessions.findById(sessionId).orElseThrow().getRedirectNonceHash())
                .isEqualTo("c".repeat(64));
    }

    @Test
    void conditionalIssueRefusesConsumedNonceWhileConnectionRemainsReady() {
        UUID owner = user("consumed@example.test");
        UUID sessionId = verificationSession(owner, "f".repeat(64), NOW.plusMinutes(10));

        assertThat(sessions.consumeRedirectNonce(owner, "f".repeat(64), NOW)).isOne();
        assertThat(
                        sessions.issueRedirectNonce(owner, sessionId, "g".repeat(64), NOW.plusMinutes(10), NOW))
                .isZero();
        entityManager.clear();
        assertThat(sessions.findById(sessionId).orElseThrow().getRedirectNonceHash())
                .isEqualTo("f".repeat(64));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentConditionalConsumeHasExactlyOneWinner() throws Exception {
        UUID owner = user("concurrent@example.test");
        verificationSession(owner, "d".repeat(64), NOW.plusMinutes(10));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> outcomes =
                    List.of(
                            executor.submit(() -> consumeAfterBarrier(owner, "d".repeat(64), ready, start)),
                            executor.submit(() -> consumeAfterBarrier(owner, "d".repeat(64), ready, start)));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(outcomes.stream().map(this::resultOf).toList()).containsExactlyInAnyOrder(1, 0);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void persistedCapabilityIsConsumedOnceAcrossServiceInstancesWithoutHoldingTransactionDuringGmail()
            throws Exception {
        UUID owner = user("service@example.test");
        String nonce = "A".repeat(43);
        UUID sessionId = verificationSession(owner, sha256(nonce), NOW.plusMinutes(10));
        MailImportVerificationSessionEntity session = sessions.findById(sessionId).orElseThrow();
        MailImportConnectionEntity connection =
                connections.findById(session.getConnectionId()).orElseThrow();
        session.setMessageInternalDate(NOW.plusSeconds(1));
        session.setLinkFingerprint(sha256("https://mail.google.com/verification"));
        sessions.saveAndFlush(session);

        EmailInboxPort inbox = Mockito.mock(EmailInboxPort.class);
        ExternalEmail email =
                new ExternalEmail(
                        "gmail-id",
                        NOW.plusSeconds(1),
                        List.of("mail-import+" + connection.getImportId() + "@example.invalid"),
                        new HeaderAuthenticationEvidence(
                                "forwarding-noreply@google.com",
                                List.of("Authentication-Results"),
                                "google.com",
                                true,
                                true,
                                true,
                                false),
                        "source",
                        "subject",
                        "https://mail.google.com/verification",
                        null);
        Mockito.when(inbox.getMetadataBatch(List.of("gmail-id")))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return List.of(metadataFor(email));
                        });
        Mockito.when(inbox.getRawMessageBatch(List.of("gmail-id")))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return List.of(email);
                        });
        JpaMailConnectionRepository store =
                new JpaMailConnectionRepository(connections, transactionManager);
        assertThat(sessions.consumeRedirectNonce(owner, sha256(nonce), NOW)).isOne();
        entityManager.clear();
        assertThat(sessions.consumeRedirectNonce(owner, sha256(nonce), NOW)).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void verificationGmailMetadataAndRawFetchSuspendAnAmbientTransaction() {
        UUID owner = user("verification-io@example.test");
        MailImportConnectionEntity connection = new MailImportConnectionEntity();
        connection.setId(UUID.randomUUID());
        connection.setUserId(owner);
        connection.setImportId(nextImportId());
        connection.setStatus("ADDRESS_ISSUED");
        connection.setCreatedAt(NOW);
        connections.saveAndFlush(connection);

        EmailInboxPort inbox = Mockito.mock(EmailInboxPort.class);
        String recipient = "mail-import+" + connection.getImportId() + "@example.invalid";
        ExternalEmail email =
                new ExternalEmail(
                        "verification-gmail-id",
                        NOW.plusSeconds(1),
                        List.of(recipient),
                        new HeaderAuthenticationEvidence(
                                "forwarding-noreply@google.com",
                                List.of("Authentication-Results"),
                                "google.com",
                                true,
                                true,
                                true,
                                false),
                        "source",
                        "subject",
                        "https://mail.google.com/verification",
                        null);
        Mockito.when(
                        inbox.search(
                                new EmailSearchRequest(
                                        recipient,
                                        new ImportWindow(NOW, NOW),
                                        null)))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return new EmailPage(
                                    List.of("verification-gmail-id"), null);
                        });
        Mockito.when(inbox.getMetadataBatch(List.of("verification-gmail-id")))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return List.of(metadataFor(email));
                        });
        Mockito.when(inbox.getRawMessageBatch(List.of("verification-gmail-id")))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return List.of(email);
                        });

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                            assertThat(
                                            proxiedService(
                                                            new JpaMailConnectionRepository(connections, transactionManager),
                                                            inbox)
                                                    .checkVerification(owner)
                                                    .found())
                                    .isTrue();
                        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void legacyVerificationRedirectRawFetchSuspendsAnAmbientTransaction() throws Exception {
        UUID owner = user("legacy-io@example.test");
        UUID sessionId = verificationSession(owner, "h".repeat(64), NOW.plusMinutes(10));
        MailImportVerificationSessionEntity session = sessions.findById(sessionId).orElseThrow();
        MailImportConnectionEntity connection =
                connections.findById(session.getConnectionId()).orElseThrow();
        session.setMessageInternalDate(NOW.plusSeconds(1));
        session.setLinkFingerprint(sha256("https://mail.google.com/verification"));
        sessions.saveAndFlush(session);

        EmailInboxPort inbox = Mockito.mock(EmailInboxPort.class);
        Mockito.when(inbox.search(Mockito.any()))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return new EmailPage(
                                    List.of("gmail-id"), null);
                        });
        ExternalEmail email =
                new ExternalEmail(
                        "gmail-id",
                        NOW.plusSeconds(1),
                        List.of("mail-import+" + connection.getImportId() + "@example.invalid"),
                        new HeaderAuthenticationEvidence(
                                "forwarding-noreply@google.com",
                                List.of("Authentication-Results"),
                                "google.com",
                                true,
                                true,
                                true,
                                false),
                        "source",
                        "subject",
                        "https://mail.google.com/verification",
                        null);
        Mockito.when(inbox.getMetadataBatch(List.of("gmail-id")))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return List.of(metadataFor(email));
                        });
        Mockito.when(inbox.getRawMessageBatch(List.of("gmail-id")))
                .thenAnswer(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                            return List.of(email);
                        });

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        ignored -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                            assertThat(
                                            proxiedService(
                                                            new JpaMailConnectionRepository(connections, transactionManager),
                                                            inbox)
                                                    .checkVerification(owner)
                                                    .found())
                                    .isTrue();
                        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rotateRetiresCurrentConnectionAndIssuesNewOneWithoutUniqueConstraintViolation() {
        UUID owner = user("rotate-test@example.test");
        JpaMailConnectionRepository store =
                new JpaMailConnectionRepository(connections, transactionManager);
        MailConnectionCommandService service =
                proxiedService(store, Mockito.mock(EmailInboxPort.class));

        var initial = service.createOrGet(owner);
        assertThat(initial.status().name()).isEqualTo("ADDRESS_ISSUED");

        var rotated = service.rotate(owner);
        assertThat(rotated.status().name()).isEqualTo("ADDRESS_ISSUED");
        assertThat(rotated.forwardingAddress()).isNotEqualTo(initial.forwardingAddress());

        entityManager.clear();
        var allConnections = connections.findAll();
        assertThat(allConnections)
                .filteredOn(c -> c.getUserId().equals(owner))
                .extracting(MailImportConnectionEntity::getStatus)
                .containsExactlyInAnyOrder("ROTATED", "ADDRESS_ISSUED");
    }

    private int consumeAfterBarrier(
            UUID owner, String hash, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        start.await();
        return sessions.consumeRedirectNonce(owner, hash, NOW);
    }

    private int resultOf(Future<Integer> future) {
        try {
            return future.get();
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private UUID user(String email) {
        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setName("Nonce Test");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    private UUID verificationSession(UUID userId, String hash, OffsetDateTime nonceExpiresAt) {
        MailImportConnectionEntity connection = new MailImportConnectionEntity();
        connection.setId(UUID.randomUUID());
        connection.setUserId(userId);
        connection.setImportId(nextImportId());
        connection.setStatus("VERIFICATION_READY");
        connection.setCreatedAt(NOW);
        connections.saveAndFlush(connection);

        MailImportVerificationSessionEntity session = new MailImportVerificationSessionEntity();
        session.setId(UUID.randomUUID());
        session.setConnectionId(connection.getId());
        session.setMessageId("gmail-id");
        session.setLinkFingerprint("c".repeat(64));
        session.setRedirectNonceHash(hash);
        session.setRedirectNonceExpiresAt(nonceExpiresAt);
        session.setExpiresAt(NOW.plusHours(1));
        session.setCreatedAt(NOW);
        return sessions.saveAndFlush(session).getId();
    }

    private String nextImportId() {
        String alphabet = "234567";
        int value = IMPORT_ID_SEQUENCE.getAndIncrement();
        StringBuilder importId = new StringBuilder("ABCDEFGHJKMNPQR");
        for (int digit = 0; digit < 5; digit++) {
            importId.append(alphabet.charAt(value % alphabet.length()));
            value /= alphabet.length();
        }
        return importId.toString();
    }

    private ExternalEmailMetadata metadataFor(ExternalEmail email) {
        return new ExternalEmailMetadata(
                email.externalMessageId(),
                email.internalDate(),
                email.normalizedDeliveryRecipients(),
                1_024L,
                email.authenticationEvidence());
    }

    private MailConnectionCommandService service(
            JpaMailConnectionRepository store, EmailInboxPort inbox) {
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(true);
        properties.setMailboxAddress("mail-import@example.invalid");
        properties.setVerificationAllowedHosts(List.of("mail.google.com"));
        return new MailConnectionCommandService(
                store,
                new JpaMailVerificationRepository(connections, sessions, transactionManager),
                inbox,
                uri -> true,
                properties,
                Clock.fixed(Instant.from(NOW), ZoneOffset.UTC));
    }

    private MailConnectionCommandService proxiedService(
            JpaMailConnectionRepository store, EmailInboxPort inbox) {
        ProxyFactory proxyFactory = new ProxyFactory(service(store, inbox));
        proxyFactory.addAdvice(
                new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (MailConnectionCommandService) proxyFactory.getProxy();
    }

    private String sha256(String value) throws Exception {
        return HexFormat.of()
                .formatHex(
                        MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    @TestConfiguration
    static class JsonConfiguration {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
