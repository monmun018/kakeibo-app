package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.receipt.domain.ReceiptEventRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        classes = KakeiboApplication.class,
        properties = {
            "app.bank-imports.mongo.reconciliation-delay-ms=36000000",
            "receipt.outbox.enabled=false"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptEventStreamTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private ReceiptEventStreamService streamService;

    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID seedOwnerAndReceipt(String ownerId) {
        UUID ownerUuid = seedOwner(ownerId);
        UUID receiptId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO receipts (id, owner_id, state, version, created_at, updated_at) VALUES (?, ?, 'PROCESSING', 1, NOW(), NOW()) ON CONFLICT (id) DO NOTHING",
                receiptId,
                ownerUuid);
        return receiptId;
    }

    private UUID seedOwner(String ownerId) {
        UUID ownerUuid;
        try {
            ownerUuid = UUID.fromString(ownerId);
        } catch (IllegalArgumentException e) {
            ownerUuid = UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        }
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, role, base_currency) VALUES (?, ?, 'pass', 'USER', 'VND') ON CONFLICT (id) DO NOTHING",
                ownerUuid,
                "user-" + ownerUuid + "@auto.kakeibo");
        return ownerUuid;
    }

    @Test
    void handoffDoesNotDropEventsCommittedBetweenSubscribeAndReplay() throws Exception {
        String ownerId = "owner-" + UUID.randomUUID();
        // Seed initial event with sequence 1
        streamService.publishEvent(
                ownerId, "receipt.processing", 1L, seedOwnerAndReceipt(ownerId), 1, "{}");

        List<String> receivedEventTypes = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch eventReceived = new CountDownLatch(2);

        // Client connects with Last-Event-ID = 0 (needs replay of 1 and any live events)
        SseEmitter emitter =
                streamService.createSubscription(
                        ownerId,
                        0L,
                        event -> {
                            receivedEventTypes.add(event.getType());
                            eventReceived.countDown();
                        });

        // Concurrently publish event with sequence 2 while handoff is occurring
        streamService.publishEvent(
                ownerId, "receipt.review-ready", 2L, seedOwnerAndReceipt(ownerId), 2, "{}");

        boolean reached = eventReceived.await(5, TimeUnit.SECONDS);
        assertThat(reached).isTrue();
        assertThat(receivedEventTypes).containsExactly("receipt.processing", "receipt.review-ready");
    }

    @Test
    void emitsStreamResetWhenLastEventIdExceedsRetentionWindow() throws Exception {
        String ownerId = "owner-" + UUID.randomUUID();
        seedOwner(ownerId);
        // Cursor is way too old (e.g. past retention)
        long expiredLastEventId = 1L;
        // Current sequence is 5000
        streamService.setCurrentSequenceForTest(ownerId, 5000L);

        List<String> eventTypes = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch latch = new CountDownLatch(1);

        streamService.createSubscription(
                ownerId,
                expiredLastEventId,
                event -> {
                    eventTypes.add(event.getType());
                    latch.countDown();
                });

        boolean reached = latch.await(3, TimeUnit.SECONDS);
        assertThat(reached).isTrue();
        assertThat(eventTypes).contains("stream.reset");
    }

    @Test
    void replaysMissedEventsInStrictSequenceOrder() {
        String ownerId = "owner-replay-order-" + UUID.randomUUID();
        streamService.publishEvent(
                ownerId, "receipt.processing", 1L, seedOwnerAndReceipt(ownerId), 1, "{}");
        streamService.publishEvent(
                ownerId, "receipt.review-ready", 2L, seedOwnerAndReceipt(ownerId), 2, "{}");
        streamService.publishEvent(
                ownerId, "draft.updated", 3L, seedOwnerAndReceipt(ownerId), 3, "{}");

        List<ReceiptEventRecord> missed = streamService.fetchEventsSince(ownerId, 1L);
        assertThat(missed).extracting(ReceiptEventRecord::getSequence).containsExactly(2L, 3L);
    }

    @Test
    void outOfOrderLiveEventsAreReorderedAndMissingGapsBackfilledFromDatabase() throws Exception {
        String ownerId = "owner-gap-" + UUID.randomUUID();
        // Seed persisted events 1, 2, 3 in database
        streamService.publishEvent(
                ownerId, "receipt.processing", 1L, seedOwnerAndReceipt(ownerId), 1, "{}");
        streamService.publishEvent(
                ownerId, "receipt.stage-progress", 2L, seedOwnerAndReceipt(ownerId), 1, "{}");
        streamService.publishEvent(
                ownerId, "receipt.review-ready", 3L, seedOwnerAndReceipt(ownerId), 1, "{}");

        List<Long> emittedSequences = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch latch = new CountDownLatch(5);

        // Client subscribes with Last-Event-ID = 0
        SseEmitter emitter =
                streamService.createSubscription(
                        ownerId,
                        0L,
                        event -> {
                            emittedSequences.add(event.getSequence());
                            latch.countDown();
                        });

        // Concurrently persist event 4 to database, but simulate live delivery where event 5 arrives
        // before 4
        streamService.publishEvent(
                ownerId, "draft.updated", 4L, seedOwnerAndReceipt(ownerId), 2, "{}");
        streamService.simulateLiveBroadcastDelivery(
                ownerId,
                new ReceiptEventRecord(5L, "draft.updated", seedOwnerAndReceipt(ownerId), 3, "{}"));

        // Wait for contiguous sequencer to detect gap (expecting 4, saw 5), query DB for 4, and emit 4
        // then 5
        boolean completed = latch.await(5, TimeUnit.SECONDS);
        assertThat(completed).isTrue();
        assertThat(emittedSequences).containsExactly(1L, 2L, 3L, 4L, 5L);
    }
}
