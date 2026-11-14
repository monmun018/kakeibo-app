package kakeibo.contexts.notifications.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.notifications.application.NotificationFilter;
import kakeibo.contexts.notifications.application.NotificationPage;
import kakeibo.contexts.notifications.application.NotificationProjection;
import kakeibo.contexts.notifications.application.NotificationProjectionService;
import kakeibo.contexts.notifications.application.NotificationRepository;
import kakeibo.contexts.notifications.application.NotificationView;
import kakeibo.contexts.notifications.application.ProjectionResult;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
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
 * Integration test for durable Notification persistence, idempotency, user isolation, and schema.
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
    UuidGenerator.class,
    NotificationPersistenceIntegrationTest.TestConfig.class
})
class NotificationPersistenceIntegrationTest {

    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 30, 0, 0, 0, 0, ZoneOffset.UTC);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_notifications_test")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @Autowired private NotificationRepository repository;
    @Autowired private NotificationProjectionService service;
    @Autowired private UserJpaRepository users;
    @Autowired private EntityManager entityManager;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void insertsOneRowForRepeatedBusinessKeyEvenWhenEventIdsDiffer() {
        UUID userId = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        NotificationProjection first =
                receiptProjection(
                        userId, receiptId, UUID.fromString("00000000-0000-0000-0000-000000000011"));
        NotificationProjection retry =
                receiptProjection(
                        userId, receiptId, UUID.fromString("00000000-0000-0000-0000-000000000012"));

        assertThat(service.project(first)).isEqualTo(ProjectionResult.CREATED);
        assertThat(service.project(retry)).isEqualTo(ProjectionResult.ALREADY_PROJECTED);
        assertThat(repository.countUnread(userId)).isEqualTo(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void sameBusinessKeyRemainsAvailableToAnotherUser() {
        UUID firstUser = fixtureUser();
        UUID secondUser = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        NotificationProjection eventOne =
                receiptProjection(
                        firstUser, receiptId, UUID.fromString("00000000-0000-0000-0000-000000000021"));
        NotificationProjection eventTwo =
                receiptProjection(
                        secondUser, receiptId, UUID.fromString("00000000-0000-0000-0000-000000000022"));

        assertThat(service.project(eventOne)).isEqualTo(ProjectionResult.CREATED);
        assertThat(service.project(eventTwo)).isEqualTo(ProjectionResult.CREATED);
        assertThat(repository.countUnread(firstUser)).isEqualTo(1);
        assertThat(repository.countUnread(secondUser)).isEqualTo(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void parametersRoundTripAsJsonObjects() {
        UUID userId = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        NotificationProjection projection =
                new NotificationProjection(
                        UUID.randomUUID(),
                        userId,
                        NotificationType.RECEIPT_READY_FOR_REVIEW,
                        NotificationCategory.RECEIPT,
                        NotificationPriority.MEDIUM,
                        Map.of("merchantName", "Starbucks", "total", 12500),
                        NotificationActionType.REVIEW_RECEIPT,
                        Map.of("receiptId", receiptId.toString()),
                        "ocr-ready:" + receiptId,
                        NOW);

        assertThat(service.project(projection)).isEqualTo(ProjectionResult.CREATED);

        NotificationPage page = repository.list(userId, NotificationFilter.ALL, 0, 10);
        assertThat(page.items()).hasSize(1);
        NotificationView view = page.items().getFirst();
        assertThat(view.contentParams())
                .isInstanceOf(Map.class)
                .containsEntry("merchantName", "Starbucks")
                .containsEntry("total", 12500);
        assertThat(view.actionParams())
                .isInstanceOf(Map.class)
                .containsEntry("receiptId", receiptId.toString());
        assertThat(view.read()).isFalse();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void readAndDismissMutationsPreserveFirstReadAtAndEnforceOwnership() {
        UUID owner = fixtureUser();
        UUID intruder = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        NotificationProjection projection = receiptProjection(owner, receiptId, UUID.randomUUID());
        assertThat(service.project(projection)).isEqualTo(ProjectionResult.CREATED);

        NotificationPage page = repository.list(owner, NotificationFilter.ALL, 0, 10);
        UUID notificationId = page.items().getFirst().id();

        // Intruder cannot mark as read or dismiss
        assertThat(repository.markRead(intruder, notificationId, NOW)).isFalse();
        assertThat(repository.dismiss(intruder, notificationId, NOW)).isFalse();

        // Owner marks as read
        OffsetDateTime firstReadAt = NOW.plusMinutes(5);
        assertThat(repository.markRead(owner, notificationId, firstReadAt)).isTrue();

        NotificationView readView =
                repository.list(owner, NotificationFilter.ALL, 0, 10).items().getFirst();
        assertThat(readView.read()).isTrue();
        assertThat(readView.readAt()).isEqualTo(firstReadAt);
        assertThat(repository.countUnread(owner)).isZero();

        // Repeated read preserves first read_at
        OffsetDateTime secondReadAt = NOW.plusMinutes(10);
        assertThat(repository.markRead(owner, notificationId, secondReadAt)).isTrue();
        NotificationView secondReadView =
                repository.list(owner, NotificationFilter.ALL, 0, 10).items().getFirst();
        assertThat(secondReadView.readAt()).isEqualTo(firstReadAt);

        // Dismiss soft-dismisses the notification
        OffsetDateTime firstDismissedAt = NOW.plusMinutes(15);
        assertThat(repository.dismiss(owner, notificationId, firstDismissedAt)).isTrue();
        assertThat(repository.list(owner, NotificationFilter.ALL, 0, 10).items()).isEmpty();
        assertThat(repository.countUnread(owner)).isZero();

        // Repeated dismiss by owner succeeds idempotently and preserves first dismissed_at
        OffsetDateTime secondDismissedAt = NOW.plusMinutes(20);
        assertThat(repository.dismiss(owner, notificationId, secondDismissedAt)).isTrue();

        NotificationEntity entity = entityManager.find(NotificationEntity.class, notificationId);
        assertThat(entity).isNotNull();
        assertThat(entity.getDismissedAt()).isEqualTo(firstDismissedAt);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void serializationFailureFailsProjectionAndDoesNotPersistEmptyJson() {
        UUID userId = fixtureUser();
        UUID receiptId = UUID.randomUUID();
        Object nonSerializableValue =
                new Object() {
                    public String getThrowing() {
                        throw new RuntimeException("Serialization failure simulation");
                    }
                };
        NotificationProjection projection =
                new NotificationProjection(
                        UUID.randomUUID(),
                        userId,
                        NotificationType.RECEIPT_READY_FOR_REVIEW,
                        NotificationCategory.RECEIPT,
                        NotificationPriority.MEDIUM,
                        Map.of("bad", nonSerializableValue),
                        NotificationActionType.REVIEW_RECEIPT,
                        Map.of("receiptId", receiptId.toString()),
                        "ocr-ready:" + receiptId,
                        NOW);

        assertThatThrownBy(() -> service.project(projection)).isInstanceOf(RuntimeException.class);

        assertThat(repository.countUnread(userId)).isZero();
        assertThat(repository.list(userId, NotificationFilter.ALL, 0, 10).items()).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void bulkMarkReadAndDismissAffectsOnlyAuthenticatedUser() {
        UUID user1 = fixtureUser();
        UUID user2 = fixtureUser();

        service.project(receiptProjection(user1, UUID.randomUUID(), UUID.randomUUID()));
        service.project(receiptProjection(user1, UUID.randomUUID(), UUID.randomUUID()));
        service.project(receiptProjection(user2, UUID.randomUUID(), UUID.randomUUID()));

        assertThat(repository.countUnread(user1)).isEqualTo(2);
        assertThat(repository.countUnread(user2)).isEqualTo(1);

        int marked = repository.markAllRead(user1, NOW);
        assertThat(marked).isEqualTo(2);
        assertThat(repository.countUnread(user1)).isZero();
        assertThat(repository.countUnread(user2)).isEqualTo(1);

        int dismissed = repository.dismissAll(user1, NOW);
        assertThat(dismissed).isEqualTo(2);
        assertThat(repository.list(user1, NotificationFilter.ALL, 0, 10).items()).isEmpty();
        assertThat(repository.list(user2, NotificationFilter.ALL, 0, 10).items()).hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void retentionDeletesStrictlyOlderRowsAndKeepsCutoffAndNewer() {
        UUID userId = fixtureUser();
        OffsetDateTime cutoff = NOW.minusDays(90);

        NotificationProjection older =
                new NotificationProjection(
                        UUID.randomUUID(),
                        userId,
                        NotificationType.EXPORT_COMPLETED,
                        NotificationCategory.EXPORT,
                        NotificationPriority.LOW,
                        Map.of(),
                        NotificationActionType.VIEW_EXPORT_JOB,
                        Map.of("exportJobId", UUID.randomUUID().toString()),
                        "export-completed:" + UUID.randomUUID(),
                        cutoff.minusSeconds(1));

        NotificationProjection exact =
                new NotificationProjection(
                        UUID.randomUUID(),
                        userId,
                        NotificationType.EXPORT_COMPLETED,
                        NotificationCategory.EXPORT,
                        NotificationPriority.LOW,
                        Map.of(),
                        NotificationActionType.VIEW_EXPORT_JOB,
                        Map.of("exportJobId", UUID.randomUUID().toString()),
                        "export-completed:" + UUID.randomUUID(),
                        cutoff);

        NotificationProjection newer =
                new NotificationProjection(
                        UUID.randomUUID(),
                        userId,
                        NotificationType.EXPORT_COMPLETED,
                        NotificationCategory.EXPORT,
                        NotificationPriority.LOW,
                        Map.of(),
                        NotificationActionType.VIEW_EXPORT_JOB,
                        Map.of("exportJobId", UUID.randomUUID().toString()),
                        "export-completed:" + UUID.randomUUID(),
                        cutoff.plusSeconds(1));

        service.project(older);
        service.project(exact);
        service.project(newer);

        int deleted = repository.deleteCreatedBefore(cutoff, 500);
        assertThat(deleted).isEqualTo(1);

        NotificationPage page = repository.list(userId, NotificationFilter.ALL, 0, 10);
        assertThat(page.items()).hasSize(2);
        assertThat(page.items())
                .extracting(NotificationView::createdAt)
                .containsExactlyInAnyOrder(exact.createdAt(), newer.createdAt());
    }

    @Test
    void migratesNotificationsSchemaWithRequiredConstraintsAndIndexes() throws Exception {
        try (Connection connection = POSTGRES.createConnection("")) {
            DatabaseMetaData metaData = connection.getMetaData();

            try (ResultSet tables = metaData.getTables(null, null, "notifications", null)) {
                assertThat(tables.next()).isTrue();
            }

            assertThat(indexExists(connection, "uq_notifications_user_dedup")).isTrue();
            assertThat(indexExists(connection, "idx_notifications_user_visible_created")).isTrue();
            assertThat(indexExists(connection, "idx_notifications_user_unread")).isTrue();
        }
    }

    private UUID fixtureUser() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setName("Notification user");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("VND");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    private NotificationProjection receiptProjection(
            UUID userId, UUID receiptId, UUID sourceEventId) {
        return new NotificationProjection(
                sourceEventId,
                userId,
                NotificationType.RECEIPT_READY_FOR_REVIEW,
                NotificationCategory.RECEIPT,
                NotificationPriority.MEDIUM,
                Map.of("merchantName", "Coffee Shop"),
                NotificationActionType.REVIEW_RECEIPT,
                Map.of("receiptId", receiptId.toString()),
                "ocr-ready:" + receiptId,
                NOW);
    }

    private boolean indexExists(Connection connection, String indexName) throws Exception {
        String sql =
                "SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND (indexname = ? OR indexname = LOWER(?))";
        try (var stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, indexName);
            stmt.setString(2, indexName);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
