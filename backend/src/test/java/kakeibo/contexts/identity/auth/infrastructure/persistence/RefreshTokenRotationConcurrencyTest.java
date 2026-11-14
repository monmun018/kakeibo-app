package kakeibo.contexts.identity.auth.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.auth.application.RefreshGrantException;
import kakeibo.contexts.identity.auth.application.RefreshReplayCipher;
import kakeibo.contexts.identity.auth.application.RefreshTokenHasher;
import kakeibo.contexts.identity.auth.application.RefreshTokenRotationService;
import kakeibo.contexts.identity.auth.application.RefreshTokenRotationService.IssuedTokenSet;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.platform.security.JwtService;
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

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(
        basePackages = {
            "kakeibo.contexts.identity.auth.infrastructure.persistence",
            "kakeibo.contexts.identity.user.infrastructure.persistence"
        })
@EnableJpaRepositories(
        basePackages = {
            "kakeibo.contexts.identity.auth.infrastructure.persistence",
            "kakeibo.contexts.identity.user.infrastructure.persistence"
        })
@Import({
    RefreshTokenRotationService.class,
    JpaRefreshTokenRepository.class,
    RefreshTokenHasher.class,
    RefreshReplayCipher.class,
    JwtService.class,
    RefreshTokenRotationConcurrencyTest.JsonConfiguration.class
})
class RefreshTokenRotationConcurrencyTest {

    private static final int ENCRYPTION_KEY_BYTES = 32;
    private static final String ENCRYPTION_KEY =
            Base64.getEncoder().encodeToString(new byte[ENCRYPTION_KEY_BYTES]);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_rotation_concurrency")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.security.jwt.secret", () -> "rotation-concurrency-secret");
        registry.add("app.security.jwt.access-expiration-seconds", () -> "3600");
        registry.add("app.security.jwt.refresh-expiration-seconds", () -> "604800");
        registry.add("app.security.refresh-token.encryption-key", () -> ENCRYPTION_KEY);
        registry.add("app.security.refresh-token.encryption-key-version", () -> "v1");
        registry.add("app.security.refresh-token.idle-expiration-seconds", () -> "86400");
        registry.add("app.security.refresh-token.absolute-expiration-seconds", () -> "604800");
        registry.add("app.security.refresh-token.replay-ttl-seconds", () -> "120");
    }

    @Autowired private RefreshTokenRotationService service;

    @Autowired private UserJpaRepository userJpaRepository;

    @Autowired private RefreshTokenJpaRepository tokenRepository;

    @Autowired private RefreshTokenFamilyJpaRepository familyRepository;

    @Autowired private RefreshRotationRequestJpaRepository replayRepository;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void sameTokenAndRequestIdCreateOneSuccessorAndReturnExactReplay() throws Exception {
        IssuedTokenSet initial = createFamily("same-id@example.com");
        UUID requestId = UUID.randomUUID();

        List<Outcome> outcomes = rotateConcurrently(initial.refreshToken(), requestId, requestId);

        assertThat(outcomes).allMatch(outcome -> outcome.error() == null);
        assertThat(outcomes.get(0).tokens()).isEqualTo(outcomes.get(1).tokens());
        assertThat(tokensInFamily(initial.familyId())).hasSize(2);
        assertThat(replaysInFamily(initial.familyId())).hasSize(1);
        assertThat(familyRepository.findById(initial.familyId()).orElseThrow().getRevokedAt()).isNull();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void sameTokenAndDifferentRequestIdsCreateOneSuccessorAndRevokeOnlyItsFamily() throws Exception {
        IssuedTokenSet affected = createFamily("reuse@example.com");
        IssuedTokenSet sibling = createFamily("sibling@example.com");

        List<Outcome> outcomes =
                rotateConcurrently(affected.refreshToken(), UUID.randomUUID(), UUID.randomUUID());

        assertThat(outcomes).filteredOn(outcome -> outcome.tokens() != null).hasSize(1);
        assertThat(outcomes)
                .filteredOn(outcome -> outcome.error() != null)
                .singleElement()
                .satisfies(
                        outcome ->
                                assertThat(outcome.error().code())
                                        .isEqualTo(RefreshGrantException.Code.TOKEN_REUSE_DETECTED));
        assertThat(tokensInFamily(affected.familyId())).hasSize(2);
        assertThat(familyRepository.findById(affected.familyId()).orElseThrow().getRevokedAt())
                .isNotNull();
        assertThat(familyRepository.findById(sibling.familyId()).orElseThrow().getRevokedAt()).isNull();
    }

    private IssuedTokenSet createFamily(String email) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UserEntity entity = new UserEntity();
        entity.setEmail(email);
        entity.setName("Rotation Test");
        entity.setPasswordHash("hash");
        entity.setRole("USER");
        entity.setBaseCurrency("VND");
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        UserEntity saved = userJpaRepository.saveAndFlush(entity);
        return service.createFamily(
                new IdentityUser(
                        saved.getId(),
                        saved.getEmail(),
                        saved.getName(),
                        saved.getPasswordHash(),
                        null,
                        saved.getRole(),
                        saved.getBaseCurrency(),
                        saved.getCreatedAt(),
                        saved.getUpdatedAt()));
    }

    private List<Outcome> rotateConcurrently(String rawToken, UUID firstId, UUID secondId)
            throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Outcome> first =
                    executor.submit(() -> rotateAfterBarrier(rawToken, firstId, ready, start));
            Future<Outcome> second =
                    executor.submit(() -> rotateAfterBarrier(rawToken, secondId, ready, start));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private Outcome rotateAfterBarrier(
            String rawToken, UUID requestId, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
        try {
            return new Outcome(service.rotate(rawToken, requestId, requestId.toString()), null);
        } catch (RefreshGrantException exception) {
            return new Outcome(null, exception);
        }
    }

    private List<RefreshTokenEntity> tokensInFamily(UUID familyId) {
        return tokenRepository.findAll().stream()
                .filter(token -> token.getFamily().getId().equals(familyId))
                .toList();
    }

    private List<RefreshRotationRequestEntity> replaysInFamily(UUID familyId) {
        return replayRepository.findAll().stream()
                .filter(replay -> replay.getFamily().getId().equals(familyId))
                .toList();
    }

    private record Outcome(IssuedTokenSet tokens, RefreshGrantException error) {}

    @TestConfiguration
    static class JsonConfiguration {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
