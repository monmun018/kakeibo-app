package kakeibo.contexts.identity.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.auth.application.AuthCommandService.AuthResult;
import kakeibo.contexts.identity.auth.application.AuthCommandService.GoogleLoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RegisterCommand;
import kakeibo.contexts.identity.user.application.UserRegisteredEvent;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.infrastructure.persistence.JpaIdentityUserRepository;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.ledger.category.application.CategoryCommandService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.DefaultCategoryProvisioningService;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.JpaCategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionCategoryUsage;
import kakeibo.platform.security.GoogleIdTokenVerifier;
import kakeibo.platform.security.GoogleIdTokenVerifier.GoogleIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Verifies against real PostgreSQL that local registration and first-time Google login create both
 * Identity user rows and default Ledger categories via {@link UserRegisteredEvent} in a single
 * atomic transaction and roll back together on provisioning failure.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = "kakeibo.contexts")
@EnableJpaRepositories(basePackages = "kakeibo.contexts")
@Import({
    JpaIdentityUserRepository.class,
    JpaCategoryRepository.class,
    CategoryQueryService.class,
    DefaultCategoryProvisioningService.class,
    AuthCommandService.class,
    AuthRegistrationProvisioningIntegrationTest.TestConfig.class
})
class AuthRegistrationProvisioningIntegrationTest {

    private static final Instant ACCESS_EXPIRES_AT = Instant.parse("2026-08-09T01:00:00Z");
    private static final Instant REFRESH_EXPIRES_AT = Instant.parse("2026-08-16T00:00:00Z");
    private static final Instant ABSOLUTE_EXPIRES_AT = Instant.parse("2026-08-23T00:00:00Z");
    private static final int EXPECTED_JAPANESE_CATEGORY_COUNT = 17;
    private static final int EXPECTED_VIETNAMESE_CATEGORY_COUNT = 15;

    private static final PostgresTestHarness POSTGRES = PostgresTestHarness.startOrNull();

    @BeforeAll
    static void requirePostgres() {
        Assumptions.assumeTrue(
                POSTGRES != null, "Neither Docker nor local PostgreSQL binaries are available");
    }

    /** Binds the active PostgreSQL datasource properties before context startup. */
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        Assumptions.assumeTrue(
                POSTGRES != null, "Neither Docker nor local PostgreSQL binaries are available");
        registry.add("spring.datasource.url", POSTGRES::jdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::username);
        registry.add("spring.datasource.password", POSTGRES::password);
    }

    @Autowired private AuthCommandService authCommandService;
    @Autowired private UserJpaRepository userJpaRepository;
    @Autowired private CategoryJpaRepository categoryJpaRepository;
    @Autowired private AtomicReference<RuntimeException> failureHook;

    @AfterEach
    void tearDown() {
        failureHook.set(null);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void registerPersistsUserAndDefaultCategoriesAtomically() {
        String email = "local-reg-" + UUID.randomUUID() + "@example.com";

        AuthResult result =
                authCommandService.register(
                        new RegisterCommand(email, "Password123!", "Local User", "ja", "127.0.0.1"));

        UserEntity persistedUser = userJpaRepository.findByEmail(email).orElseThrow();
        List<CategoryEntity> categories =
                categoryJpaRepository.findByUserIdOrderBySortOrderAscNameAsc(persistedUser.getId());
        assertThat(result.userId()).isEqualTo(persistedUser.getId());
        assertThat(categories).hasSize(EXPECTED_JAPANESE_CATEGORY_COUNT);
        assertThat(categories).extracting(CategoryEntity::getName).contains("食費", "給与");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void googleLoginFirstSignInPersistsUserAndDefaultCategoriesAtomically() {
        String email = "google-reg-" + UUID.randomUUID() + "@example.com";
        String token = "google-token-" + email;

        AuthResult result = authCommandService.googleLogin(new GoogleLoginCommand(token, "vi"));

        UserEntity persistedUser = userJpaRepository.findByEmail(email).orElseThrow();
        List<CategoryEntity> categories =
                categoryJpaRepository.findByUserIdOrderBySortOrderAscNameAsc(persistedUser.getId());
        assertThat(result.userId()).isEqualTo(persistedUser.getId());
        assertThat(categories).hasSize(EXPECTED_VIETNAMESE_CATEGORY_COUNT);
        assertThat(categories).extracting(CategoryEntity::getName).contains("Ăn uống", "Lương");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void registerRollsBackCreatedUserWhenDefaultCategoryProvisioningFails() {
        String email = "rollback-reg-" + UUID.randomUUID() + "@example.com";
        long categoryCountBefore = categoryJpaRepository.count();
        failureHook.set(new IllegalStateException("Simulated category provisioning failure"));

        assertThatThrownBy(
                        () ->
                                authCommandService.register(
                                        new RegisterCommand(email, "Password123!", "Rollback User", "ja", "127.0.0.1")))
                .isExactlyInstanceOf(IllegalStateException.class)
                .hasMessage("Simulated category provisioning failure");

        assertThat(userJpaRepository.findByEmail(email)).isEmpty();
        assertThat(categoryJpaRepository.count()).isEqualTo(categoryCountBefore);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void googleLoginRollsBackCreatedUserWhenDefaultCategoryProvisioningFails() {
        String email = "rollback-google-" + UUID.randomUUID() + "@example.com";
        String token = "google-token-" + email;
        long categoryCountBefore = categoryJpaRepository.count();
        failureHook.set(new IllegalStateException("Simulated Google category provisioning failure"));

        assertThatThrownBy(() -> authCommandService.googleLogin(new GoogleLoginCommand(token, "en")))
                .isExactlyInstanceOf(IllegalStateException.class)
                .hasMessage("Simulated Google category provisioning failure");

        assertThat(userJpaRepository.findByEmail(email)).isEmpty();
        assertThat(categoryJpaRepository.count()).isEqualTo(categoryCountBefore);
    }

    /** Minimal test collaborators wiring Identity auth and Ledger category provisioning on Postgres. */
    @TestConfiguration
    static class TestConfig {

        @Bean
        AtomicReference<RuntimeException> failureHook() {
            return new AtomicReference<>();
        }

        /** Registers a late-ordered listener to simulate failures after category provisioning. */
        @Bean
        Object failingRegistrationListener(AtomicReference<RuntimeException> failureHook) {
            return new Object() {
                @EventListener
                @Order(Ordered.LOWEST_PRECEDENCE)
                public void afterProvisioning(UserRegisteredEvent event) {
                    RuntimeException failure = failureHook.get();
                    if (failure != null) {
                        throw failure;
                    }
                }
            };
        }

        @Bean
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        CategoryCommandService categoryCommandService(
                CategoryRepository categories, ApplicationEventPublisher applicationEvents, Clock clock) {
            return new CategoryCommandService(
                    categories, mock(TransactionCategoryUsage.class), applicationEvents, clock);
        }

        @Bean
        PasswordHasher passwordHasher() {
            return new PasswordHasher() {
                @Override
                public String hash(String rawPassword) {
                    return "hashed:" + rawPassword;
                }

                @Override
                public boolean matches(String rawPassword, String encodedPassword) {
                    return ("hashed:" + rawPassword).equals(encodedPassword);
                }
            };
        }

        @Bean
        GoogleIdTokenVerifier googleIdTokenVerifier() {
            GoogleIdTokenVerifier verifier = mock(GoogleIdTokenVerifier.class);
            when(verifier.verify(any()))
                    .thenAnswer(
                            invocation -> {
                                String idToken = invocation.getArgument(0);
                                String email = idToken.replace("google-token-", "");
                                return new GoogleIdentity("sub-" + email, email, "Google User");
                            });
            return verifier;
        }

        @Bean
        RefreshTokenRotationService refreshTokenRotationService() {
            RefreshTokenRotationService mockService = mock(RefreshTokenRotationService.class);
            when(mockService.createFamily(any()))
                    .thenAnswer(
                            invocation -> {
                                IdentityUser user = invocation.getArgument(0);
                                return new RefreshTokenRotationService.IssuedTokenSet(
                                        user.id(),
                                        "access-token",
                                        "refresh-token",
                                        "Bearer",
                                        UUID.randomUUID(),
                                        0,
                                        ACCESS_EXPIRES_AT,
                                        REFRESH_EXPIRES_AT,
                                        ABSOLUTE_EXPIRES_AT);
                            });
            return mockService;
        }

        @Bean
        AuthRateLimiter authRateLimiter(Clock clock) {
            return new AuthRateLimiter(clock);
        }
    }

    /**
     * Starts a Testcontainers PostgreSQL 18 instance when Docker is available, or falls back to an
     * ephemeral local PostgreSQL cluster via {@code initdb}/{@code pg_ctl} when running without a
     * local Docker daemon.
     */
    private record PostgresTestHarness(String jdbcUrl, String username, String password) {

        private static final String DATABASE_NAME = "kakeibo_auth_provisioning_it";
        private static final String DATABASE_USER = "kakeibo";

        /**
         * Provisions a PostgreSQL test instance via Testcontainers when Docker is reachable, or an
         * ephemeral local {@code initdb} cluster when Docker is unavailable. Returns {@code null}
         * when neither option is available.
         */
        static PostgresTestHarness startOrNull() {
            try {
                if (DockerClientFactory.instance().isDockerAvailable()) {
                    PostgreSQLContainer container =
                            new PostgreSQLContainer("postgres:18-alpine")
                                    .withDatabaseName(DATABASE_NAME)
                                    .withUsername(DATABASE_USER)
                                    .withPassword(DATABASE_USER);
                    container.start();
                    return new PostgresTestHarness(
                            container.getJdbcUrl(), container.getUsername(), container.getPassword());
                }
            } catch (Throwable ignored) {
                // Fall through to ephemeral local PostgreSQL cluster
            }
            return startLocalPostgresClusterOrNull();
        }

        private static PostgresTestHarness startLocalPostgresClusterOrNull() {
            String pgBinDir = resolvePgBinDir();
            if (pgBinDir == null) {
                return null;
            }
            try {
                // Step 1: Initialize and start an isolated temporary PostgreSQL cluster.
                Path dataDir = Files.createTempDirectory("kakeibo-auth-pg-test-");
                int port;
                try (ServerSocket socket = new ServerSocket(0)) {
                    port = socket.getLocalPort();
                }
                runCommand(
                        List.of(
                                pgBinDir + "/initdb",
                                "-D",
                                dataDir.toString(),
                                "-U",
                                DATABASE_USER,
                                "-A",
                                "trust",
                                "--encoding=UTF8",
                                "--no-locale"));
                runCommand(
                        List.of(
                                pgBinDir + "/pg_ctl",
                                "-D",
                                dataDir.toString(),
                                "-l",
                                dataDir.resolve("postgres.log").toString(),
                                "-o",
                                "-p " + port + " -h 127.0.0.1 -k ''",
                                "-w",
                                "start"));

                // Step 2: Create database and install uuidv7() shim for PostgreSQL versions < 18.
                runCommand(
                        List.of(
                                pgBinDir + "/createdb",
                                "-h",
                                "127.0.0.1",
                                "-p",
                                String.valueOf(port),
                                "-U",
                                DATABASE_USER,
                                DATABASE_NAME));
                runCommand(
                        List.of(
                                pgBinDir + "/psql",
                                "-h",
                                "127.0.0.1",
                                "-p",
                                String.valueOf(port),
                                "-U",
                                DATABASE_USER,
                                "-d",
                                DATABASE_NAME,
                                "-c",
                                "DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname = 'uuidv7') THEN "
                                        + "CREATE FUNCTION pg_catalog.uuidv7() RETURNS uuid LANGUAGE sql AS 'SELECT gen_random_uuid()'; "
                                        + "END IF; END $$;"));
                Runtime.getRuntime()
                        .addShutdownHook(
                                new Thread(
                                        () -> {
                                            try {
                                                runCommand(
                                                        List.of(
                                                                pgBinDir + "/pg_ctl",
                                                                "-D",
                                                                dataDir.toString(),
                                                                "-m",
                                                                "immediate",
                                                                "stop"));
                                            } catch (Exception ignored) {
                                            }
                                        }));
                return new PostgresTestHarness(
                        "jdbc:postgresql://127.0.0.1:" + port + "/" + DATABASE_NAME,
                        DATABASE_USER,
                        "");
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to start local PostgreSQL test cluster", ex);
            }
        }

        private static String resolvePgBinDir() {
            for (String candidate :
                    List.of(
                            "/opt/homebrew/opt/postgresql@18/bin",
                            "/usr/local/opt/postgresql@18/bin",
                            "/usr/lib/postgresql/18/bin",
                            "/opt/homebrew/opt/postgresql@17/bin",
                            "/usr/local/opt/postgresql@17/bin",
                            "/usr/lib/postgresql/17/bin",
                            "/opt/homebrew/opt/postgresql@16/bin",
                            "/usr/local/opt/postgresql@16/bin",
                            "/usr/lib/postgresql/16/bin")) {
                if (Files.isExecutable(Paths.get(candidate, "initdb"))) {
                    return candidate;
                }
            }
            return null;
        }

        private static void runCommand(List<String> command) throws Exception {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output =
                    new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException(
                        "Command failed (" + exitCode + "): " + command + "\n" + output);
            }
        }
    }
}
