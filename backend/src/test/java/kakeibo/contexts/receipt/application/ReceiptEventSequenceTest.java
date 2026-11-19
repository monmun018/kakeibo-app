package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.infrastructure.messaging.ReceiptEventOutboxPublisher;
import kakeibo.contexts.receipt.infrastructure.messaging.ReceiptOcrRabbitConfig;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ReceiptEventSequenceTest.TestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptEventSequenceTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {RabbitAutoConfiguration.class})
    @EntityScan(basePackages = "kakeibo.contexts.receipt.infrastructure.persistence")
    @EnableJpaRepositories(basePackages = "kakeibo.contexts.receipt.infrastructure.persistence")
    @Import({
        ReceiptUserEventCursorService.class,
        ReceiptJsonCodec.class,
        ReceiptEventOutboxPublisher.class,
        JpaReceiptEventRepository.class
    })
    static class TestConfig {
        @Bean
        RabbitTemplate rabbitTemplate() {
            return mock(RabbitTemplate.class);
        }
    }

    @Autowired private ReceiptUserEventCursorService cursorService;

    @Autowired private ReceiptEventOutboxPublisher outboxPublisher;

    @Autowired private ReceiptEventRepository eventRepo;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Allocates monotonically increasing sequence per owner")
    void allocatesMonotonicallyIncreasingSequencePerOwner() {
        UUID ownerUuid = UUID.randomUUID();
        String ownerId = ownerUuid.toString();
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, role, base_currency) VALUES (?, ?, 'pass', 'USER', 'VND')",
                ownerUuid,
                "user-" + ownerUuid + "@example.com");
        long seq1 = cursorService.allocateNextSequence(ownerId);
        long seq2 = cursorService.allocateNextSequence(ownerId);
        long seq3 = cursorService.allocateNextSequence(ownerId);

        assertThat(seq1).isEqualTo(1L);
        assertThat(seq2).isEqualTo(2L);
        assertThat(seq3).isEqualTo(3L);
    }

    @Test
    @Transactional
    @DisplayName("Publishes pending outbox events to RabbitMQ fanout exchange and marks published")
    void publishesPendingOutboxEvents() {
        UUID ownerId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        // Insert owner and receipt to satisfy foreign keys
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, role, base_currency) VALUES (?, ?, 'pass', 'USER', 'VND')",
                ownerId,
                "user-" + ownerId + "@example.com");
        jdbcTemplate.update(
                "INSERT INTO receipts (id, owner_id, state, version) VALUES (?, ?, 'REVIEW_READY', 1)",
                receiptId,
                ownerId);

        ReceiptEvent event =
                new ReceiptEvent(
                        UUID.randomUUID(),
                        ownerId,
                        1L,
                        receiptId,
                        1L,
                        "receipt.review-ready",
                        "{\"status\":\"REVIEW_READY\"}");
        eventRepo.save(event);

        int published = outboxPublisher.publishPendingEvents();
        assertThat(published).isGreaterThanOrEqualTo(1);

        verify(rabbitTemplate)
                .convertAndSend(
                        eq(ReceiptOcrRabbitConfig.RECEIPT_EVENTS_FANOUT),
                        eq(""),
                        argThat((String message) -> message.contains(ownerId.toString())
                                && message.contains("receipt.review-ready")));

        ReceiptEvent updated = eventRepo.findById(event.getId()).orElseThrow();
        assertThat(updated.getPublishedAt()).isNotNull();
    }
}
