package kakeibo.contexts.notifications.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.dataportability.shared.application.ExportJobCompletedV1;
import kakeibo.contexts.dataportability.shared.application.ExportJobFailedV1;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdReachedV1;
import kakeibo.contexts.notifications.application.NotificationFilter;
import kakeibo.contexts.notifications.application.NotificationPage;
import kakeibo.contexts.notifications.application.NotificationProjectionService;
import kakeibo.contexts.notifications.application.NotificationRepository;
import kakeibo.contexts.notifications.application.NotificationView;
import kakeibo.contexts.notifications.infrastructure.persistence.JpaNotificationRepository;
import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;
import kakeibo.platform.id.UuidGenerator;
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

/**
 * PostgreSQL integration test verifying idempotent notification event projection, retry safety,
 * exact structured mapping, and input rejection.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Import({
    JpaNotificationRepository.class,
    NotificationProjectionService.class,
    NotificationEventMapper.class,
    NotificationProjectionConsumer.class,
    UuidGenerator.class,
    NotificationProjectionIntegrationTest.TestConfig.class
})
class NotificationProjectionIntegrationTest {

    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 30, 0, 0, 0, 0, ZoneOffset.UTC);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_projection_test")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @Autowired private NotificationRepository repository;
    @Autowired private NotificationProjectionConsumer consumer;
    @Autowired private UserJpaRepository users;
    @Autowired private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void sameBusinessFactWithDifferentSourceEventIdProducesOneRow() throws Exception {
        UUID userId = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        UUID sourceEventId1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID sourceEventId2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

        ReceiptReadyForReviewV1 firstEvent =
                new ReceiptReadyForReviewV1(sourceEventId1, userId, receiptId, NOW);
        ReceiptReadyForReviewV1 retryEvent =
                new ReceiptReadyForReviewV1(sourceEventId2, userId, receiptId, NOW.plusSeconds(30));

        String firstPayload = objectMapper.writeValueAsString(firstEvent);
        String retryPayload = objectMapper.writeValueAsString(retryEvent);

        consumer.consume("receipt.review.ready.v1", firstPayload);
        consumer.consume("receipt.review.ready.v1", retryPayload);

        assertThat(repository.countUnread(userId)).isEqualTo(1);
        NotificationPage page = repository.list(userId, NotificationFilter.ALL, 0, 10);
        assertThat(page.items()).hasSize(1);
        assertThat(page.total()).isEqualTo(1);
        NotificationView view = page.items().getFirst();
        assertThat(view.actionParams()).containsEntry("receiptId", receiptId.toString());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void allFiveApprovedRoutesProjectDurableNotifications() throws Exception {
        UUID userId = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID exportCompletedId = UUID.randomUUID();
        UUID exportFailedId = UUID.randomUUID();
        UUID budgetId = UUID.randomUUID();

        // 1. Receipt review ready
        ReceiptReadyForReviewV1 receiptEvent =
                new ReceiptReadyForReviewV1(UUID.randomUUID(), userId, receiptId, NOW);
        consumer.consume("receipt.review.ready.v1", objectMapper.writeValueAsString(receiptEvent));

        // 2. Mail import candidate ready
        MailImportCandidateReadyV1 mailEvent =
                new MailImportCandidateReadyV1(UUID.randomUUID(), userId, candidateId, NOW.plusSeconds(1));
        consumer.consume("mail.candidate.ready.v1", objectMapper.writeValueAsString(mailEvent));

        // 3. Export completed
        ExportJobCompletedV1 exportCompletedEvent =
                new ExportJobCompletedV1(
                        UUID.randomUUID(), userId, exportCompletedId, ExportType.BACKUP, NOW.plusSeconds(2));
        consumer.consume(
                "export.job.completed.v1", objectMapper.writeValueAsString(exportCompletedEvent));

        // 4. Export failed
        ExportJobFailedV1 exportFailedEvent =
                new ExportJobFailedV1(
                        UUID.randomUUID(), userId, exportFailedId, ExportType.TRANSACTIONS, NOW.plusSeconds(3));
        consumer.consume("export.job.failed.v1", objectMapper.writeValueAsString(exportFailedEvent));

        // 5. Budget threshold 80
        BudgetThresholdReachedV1 budget80Event =
                new BudgetThresholdReachedV1(
                        UUID.randomUUID(), userId, budgetId, "2026-08", 80, NOW.plusSeconds(4));
        consumer.consume("budget.threshold.reached.v1", objectMapper.writeValueAsString(budget80Event));

        // 6. Budget threshold 100
        BudgetThresholdReachedV1 budget100Event =
                new BudgetThresholdReachedV1(
                        UUID.randomUUID(), userId, budgetId, "2026-08", 100, NOW.plusSeconds(5));
        consumer.consume(
                "budget.threshold.reached.v1", objectMapper.writeValueAsString(budget100Event));

        assertThat(repository.countUnread(userId)).isEqualTo(6);
        NotificationPage page = repository.list(userId, NotificationFilter.ALL, 0, 10);
        assertThat(page.items()).hasSize(6);
        assertThat(page.total()).isEqualTo(6);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void malformedOrInvalidPayloadsDoNotCreateRows() {
        UUID userId = fixtureUser();

        // Malformed JSON
        assertThatThrownBy(() -> consumer.consume("receipt.review.ready.v1", "{malformed"))
                .isInstanceOf(IllegalArgumentException.class);

        // Unsupported route
        assertThatThrownBy(() -> consumer.consume("unsupported.route", "{}"))
                .isInstanceOf(IllegalArgumentException.class);

        // Invalid budget threshold (e.g. 50)
        String invalidThresholdPayload =
                """
                {"eventId":"018d3b5c-4f11-7a2e-8c33-111111111111","userId":"%s","budgetId":"%s","month":"2026-08","threshold":50,"occurredAt":"2026-08-30T00:00:00Z"}
                """
                        .formatted(userId, UUID.randomUUID());
        assertThatThrownBy(
                        () -> consumer.consume("budget.threshold.reached.v1", invalidThresholdPayload))
                .isInstanceOf(IllegalArgumentException.class);

        // Invalid budget month
        String invalidMonthPayload =
                """
                {"eventId":"018d3b5c-4f11-7a2e-8c33-111111111111","userId":"%s","budgetId":"%s","month":"2026-13","threshold":80,"occurredAt":"2026-08-30T00:00:00Z"}
                """
                        .formatted(userId, UUID.randomUUID());
        assertThatThrownBy(() -> consumer.consume("budget.threshold.reached.v1", invalidMonthPayload))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(repository.countUnread(userId)).isZero();
        assertThat(repository.list(userId, NotificationFilter.ALL, 0, 10).items()).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void persistedRowsStoreNoRenderedPresentationOrUrls() throws Exception {
        UUID userId = fixtureUser();
        UUID exportJobId = UUID.randomUUID();

        ExportJobCompletedV1 exportEvent =
                new ExportJobCompletedV1(UUID.randomUUID(), userId, exportJobId, ExportType.BACKUP, NOW);
        consumer.consume("export.job.completed.v1", objectMapper.writeValueAsString(exportEvent));

        NotificationPage page = repository.list(userId, NotificationFilter.ALL, 0, 10);
        assertThat(page.items()).hasSize(1);
        NotificationView view = page.items().getFirst();

        assertThat(view.contentParams()).doesNotContainKey("title");
        assertThat(view.contentParams()).doesNotContainKey("message");
        assertThat(view.actionParams()).doesNotContainKey("url");
        assertThat(view.actionParams()).doesNotContainKey("actionUrl");
        assertThat(view.actionParams()).containsEntry("exportType", "BACKUP");
        assertThat(view.actionParams()).containsEntry("exportJobId", exportJobId.toString());
    }

    private UUID fixtureUser() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setName("Projection user");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("VND");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
