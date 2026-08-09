package kakeibo.contexts.imports.mail.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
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
      "kakeibo.contexts.identity.infrastructure.persistence",
      "kakeibo.contexts.imports.mail.infrastructure.persistence"
    })
@EnableJpaRepositories(
    basePackages = {
      "kakeibo.contexts.identity.infrastructure.persistence",
      "kakeibo.contexts.imports.mail.infrastructure.persistence"
    })
@Import(MailImportRedirectNonceIntegrationTest.JsonConfiguration.class)
class MailImportRedirectNonceIntegrationTest {
  private static final OffsetDateTime NOW =
      OffsetDateTime.of(2026, 8, 9, 12, 0, 0, 0, ZoneOffset.UTC);
  private static final AtomicInteger IMPORT_ID_SEQUENCE = new AtomicInteger();

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine")
          .withDatabaseName("kakeibo_mail_import_nonce")
          .withUsername("kakeibo")
          .withPassword("kakeibo");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired private UserRepository users;
  @Autowired private MailImportConnectionRepository connections;
  @Autowired private MailImportVerificationSessionRepository sessions;
  @Autowired private EntityManager entityManager;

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
    return "ABCDEFGHJKMNPQRSTVW"
        + alphabet.charAt(IMPORT_ID_SEQUENCE.getAndIncrement() % alphabet.length());
  }

  @TestConfiguration
  static class JsonConfiguration {
    @Bean
    ObjectMapper objectMapper() {
      return new ObjectMapper();
    }
  }
}
