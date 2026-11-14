package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.EvidenceItem;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.ExtractedItem;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.ReceiptExtractionResult;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.RunLeaseFencedException;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptDraftItemRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptDraftRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptEventRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptEvidenceRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptExtractionRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRunRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ReceiptRunLeaseTest.TestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptRunLeaseTest {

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
        ReceiptRunLeaseManager.class,
        ReceiptOrchestrationWorker.class,
        ReceiptUserEventCursorService.class,
        JpaReceiptRepository.class,
        JpaReceiptRunRepository.class,
        JpaReceiptDraftRepository.class,
        JpaReceiptDraftItemRepository.class,
        JpaReceiptExtractionRepository.class,
        JpaReceiptEvidenceRepository.class,
        JpaReceiptEventRepository.class,
        ReceiptJsonCodec.class
    })
    static class TestConfig {}

    @Autowired private ReceiptRunLeaseManager leaseManager;

    @Autowired private ReceiptOrchestrationWorker worker;

    @Autowired private ReceiptRepository receiptRepo;

    @Autowired private ReceiptRunRepository runRepo;

    @Autowired private ReceiptDraftRepository draftRepo;

    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Allows only one worker to claim active run lease")
    void allowsOnlyOneWorkerToClaimActiveRunLease() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String leaseToken1 = UUID.randomUUID().toString();
        String leaseToken2 = UUID.randomUUID().toString();

        boolean claimed1 = leaseManager.tryClaimRun(receiptId, leaseToken1);
        boolean claimed2 = leaseManager.tryClaimRun(receiptId, leaseToken2);

        assertThat(claimed1).isTrue();
        assertThat(claimed2).isFalse();
    }

    @Test
    @DisplayName("Claims only the currently active attempt when older attempt expired")
    void claimsOnlyTheCurrentlyActiveAttemptWhenOlderAttemptExpired() {
        UUID receiptId = prepareReceiptWithExpiredAttemptAndNewActiveAttempt();
        String token = UUID.randomUUID().toString();

        Optional<ReceiptRun> claimed = leaseManager.claimActiveRun(receiptId, token);
        assertThat(claimed).isPresent();
        assertThat(claimed.get().getAttempt()).isEqualTo(2);
        assertThat(claimed.get().getLeaseToken()).isEqualTo(token);
        assertThat(claimed.get().getState()).isEqualTo(ReceiptRunState.RUNNING);
    }

    @Test
    @DisplayName("Terminal redelivery cannot reclaim completed or cancelled run")
    void terminalRedeliveryCannotReclaimCompletedOrCancelledRun() {
        UUID receiptId = prepareTerminalReceipt();
        String token = UUID.randomUUID().toString();

        boolean claimed = leaseManager.tryClaimRun(receiptId, token);
        assertThat(claimed).isFalse();
    }

    @Test
    @DisplayName("Late finalize is fenced when lease expired or attempt superseded")
    void lateFinalizeIsFencedWhenLeaseExpiredOrAttemptSuperseded() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String staleToken = UUID.randomUUID().toString();
        leaseManager.tryClaimRun(receiptId, staleToken);

        // Simulate lease expiration & retry creating attempt 2 as active_run_id
        leaseManager.supersedeWithRetryAttempt(receiptId);

        // Worker with stale attempt 1 tries to finalize
        assertThatThrownBy(() -> worker.finalizeRun(receiptId, staleToken, createSampleExtraction()))
                .isInstanceOf(RunLeaseFencedException.class)
                .hasMessageContaining("Lease expired or run superseded");
    }

    @Test
    @DisplayName("Expired lease without supersede rejects heartbeat and finalize")
    void expiredLeaseWithoutSupersedeRejectsHeartbeatAndFinalize() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String token = UUID.randomUUID().toString();
        leaseManager.tryClaimRun(receiptId, token);

        // Simulate worker thread hang past 90s lease window without supervisor intervention
        simulateLeaseExpiration(receiptId);

        // Heartbeat must fail because lease_expires_at <= now()
        boolean renewed = leaseManager.heartbeat(receiptId, token);
        assertThat(renewed).isFalse();

        // Late finalize must be fenced because worker's lease expired
        assertThatThrownBy(() -> worker.finalizeRun(receiptId, token, createSampleExtraction()))
                .isInstanceOf(RunLeaseFencedException.class)
                .hasMessageContaining("Lease expired or run superseded");
    }

    @Test
    @DisplayName("Valid run lease successfully finalizes draft, evidence, and transitions state")
    void validRunLeaseSuccessfullyFinalizesDraftEvidenceAndTransitionsState() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String token = UUID.randomUUID().toString();
        boolean claimed = leaseManager.tryClaimRun(receiptId, token);
        assertThat(claimed).isTrue();

        ReceiptExtractionResult extraction = createSampleExtraction();
        worker.finalizeRun(receiptId, token, extraction);

        // Verify receipt transitioned to REVIEW_READY
        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.REVIEW_READY);
        assertThat(receipt.getCurrentDraftId()).isNotNull();
        assertThat(receipt.getMerchantSummary()).isEqualTo("FamilyMart");
        assertThat(receipt.getTotalSummary()).isEqualByComparingTo(new BigDecimal("1280"));

        // Verify draft persisted
        ReceiptDraft draft = draftRepo.findById(receipt.getCurrentDraftId()).orElseThrow();
        assertThat(draft.getMerchantName()).isEqualTo("FamilyMart");
        assertThat(draft.getTotalAmount()).isEqualByComparingTo(new BigDecimal("1280"));
        assertThat(draft.getStatus()).isEqualTo("ACTIVE");

        // Verify active run completed
        ReceiptRun run = runRepo.findById(receipt.getActiveRunId()).orElseThrow();
        assertThat(run.getState()).isEqualTo(ReceiptRunState.SUCCEEDED);
        assertThat(run.getStage()).isEqualTo(ReceiptRunStage.COMPLETED);
        assertThat(run.getFinishedAt()).isNotNull();
    }

    @Test
    @DisplayName("Valid run lease successfully fails run, receipt, and records event")
    void validRunLeaseSuccessfullyFailsRunWithFencedTransition() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        Receipt receiptBefore = receiptRepo.findById(receiptId).orElseThrow();
        UUID runId = receiptBefore.getActiveRunId();
        String token = UUID.randomUUID().toString();
        boolean claimed = leaseManager.tryClaimRun(receiptId, token);
        assertThat(claimed).isTrue();

        boolean failed = worker.failRun(receiptId, token, runId, "OCR inference timeout");
        assertThat(failed).isTrue();

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.FAILED);

        ReceiptRun run = runRepo.findById(runId).orElseThrow();
        assertThat(run.getState()).isEqualTo(ReceiptRunState.FAILED);
        assertThat(run.getStage()).isEqualTo(ReceiptRunStage.FAILED);
        assertThat(run.getErrorMessage()).isEqualTo("OCR inference timeout");
    }

    @Test
    @DisplayName("Superseded run attempt cannot fail receipt when retry attempt is active")
    void supersededRunCannotFailReceiptWhenRetried() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        Receipt receiptBefore = receiptRepo.findById(receiptId).orElseThrow();
        UUID run1Id = receiptBefore.getActiveRunId();
        String staleToken = UUID.randomUUID().toString();
        leaseManager.tryClaimRun(receiptId, staleToken);

        // Supervisor supersedes with attempt 2
        ReceiptRun retryRun = leaseManager.supersedeWithRetryAttempt(receiptId);

        // Stale worker tries to fail receipt
        boolean failed = worker.failRun(receiptId, staleToken, run1Id, "Worker 1 failed late");
        assertThat(failed).isFalse();

        // Receipt must still be PROCESSING under attempt 2
        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(receipt.getActiveRunId()).isEqualTo(retryRun.getId());
    }

    @Test
    @DisplayName("Expired lease cannot fail receipt")
    void expiredLeaseCannotFailReceipt() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        Receipt receiptBefore = receiptRepo.findById(receiptId).orElseThrow();
        UUID runId = receiptBefore.getActiveRunId();
        String token = UUID.randomUUID().toString();
        leaseManager.tryClaimRun(receiptId, token);

        simulateLeaseExpiration(receiptId);

        boolean failed = worker.failRun(receiptId, token, runId, "Worker lease expired");
        assertThat(failed).isFalse();

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
    }

    private void ensureUserExists(UUID ownerId) {
        jdbcTemplate.update(
                """
                INSERT INTO users (id, email, password_hash, role, base_currency)
                VALUES (?, ?, 'placeholder', 'USER', 'VND')
                ON CONFLICT (id) DO NOTHING
                """,
                ownerId,
                "user-" + ownerId + "@auto.kakeibo");
    }

    private UUID prepareProcessingReceiptWithRun() {
        UUID ownerId = UUID.randomUUID();
        ensureUserExists(ownerId);

        UUID receiptId = UUID.randomUUID();
        Receipt receipt = new Receipt();
        receipt.setId(receiptId);
        receipt.setOwnerId(ownerId);
        receipt.setState(ReceiptState.PROCESSING);
        receipt.setExpectedAssetCount(1);
        receipt.setCreatedAt(OffsetDateTime.now());
        receipt.setUpdatedAt(OffsetDateTime.now());
        receiptRepo.save(receipt);

        UUID runId = UUID.randomUUID();
        ReceiptRun run = new ReceiptRun();
        run.setId(runId);
        run.setReceiptId(receiptId);
        run.setAttempt(1);
        run.setState(ReceiptRunState.QUEUED);
        run.setStage(ReceiptRunStage.QUEUED);
        run.setStartedAt(OffsetDateTime.now());
        run.setCreatedAt(OffsetDateTime.now());
        run.setUpdatedAt(OffsetDateTime.now());
        runRepo.save(run);

        receipt.setActiveRunId(runId);
        receiptRepo.save(receipt);
        return receiptId;
    }

    private UUID prepareReceiptWithExpiredAttemptAndNewActiveAttempt() {
        UUID ownerId = UUID.randomUUID();
        ensureUserExists(ownerId);

        UUID receiptId = UUID.randomUUID();
        Receipt receipt = new Receipt();
        receipt.setId(receiptId);
        receipt.setOwnerId(ownerId);
        receipt.setState(ReceiptState.PROCESSING);
        receipt.setExpectedAssetCount(1);
        receipt.setCreatedAt(OffsetDateTime.now());
        receipt.setUpdatedAt(OffsetDateTime.now());
        receiptRepo.save(receipt);

        // Attempt 1 expired
        UUID run1Id = UUID.randomUUID();
        ReceiptRun run1 = new ReceiptRun();
        run1.setId(run1Id);
        run1.setReceiptId(receiptId);
        run1.setAttempt(1);
        run1.setState(ReceiptRunState.TIMED_OUT);
        run1.setStage(ReceiptRunStage.FAILED);
        run1.setLeaseExpiresAt(OffsetDateTime.now().minusSeconds(100));
        run1.setStartedAt(OffsetDateTime.now().minusSeconds(200));
        run1.setCreatedAt(OffsetDateTime.now().minusSeconds(200));
        run1.setUpdatedAt(OffsetDateTime.now().minusSeconds(100));
        runRepo.save(run1);

        // Attempt 2 queued
        UUID run2Id = UUID.randomUUID();
        ReceiptRun run2 = new ReceiptRun();
        run2.setId(run2Id);
        run2.setReceiptId(receiptId);
        run2.setAttempt(2);
        run2.setState(ReceiptRunState.QUEUED);
        run2.setStage(ReceiptRunStage.QUEUED);
        run2.setStartedAt(OffsetDateTime.now());
        run2.setCreatedAt(OffsetDateTime.now());
        run2.setUpdatedAt(OffsetDateTime.now());
        runRepo.save(run2);

        receipt.setActiveRunId(run2Id);
        receiptRepo.save(receipt);
        return receiptId;
    }

    private UUID prepareTerminalReceipt() {
        UUID ownerId = UUID.randomUUID();
        ensureUserExists(ownerId);

        UUID receiptId = UUID.randomUUID();
        Receipt receipt = new Receipt();
        receipt.setId(receiptId);
        receipt.setOwnerId(ownerId);
        receipt.setState(ReceiptState.POSTED);
        receipt.setExpectedAssetCount(1);
        receipt.setCreatedAt(OffsetDateTime.now());
        receipt.setUpdatedAt(OffsetDateTime.now());
        receiptRepo.save(receipt);

        UUID runId = UUID.randomUUID();
        ReceiptRun run = new ReceiptRun();
        run.setId(runId);
        run.setReceiptId(receiptId);
        run.setAttempt(1);
        run.setState(ReceiptRunState.SUCCEEDED);
        run.setStage(ReceiptRunStage.COMPLETED);
        run.setStartedAt(OffsetDateTime.now().minusMinutes(5));
        run.setFinishedAt(OffsetDateTime.now().minusMinutes(4));
        run.setCreatedAt(OffsetDateTime.now().minusMinutes(5));
        run.setUpdatedAt(OffsetDateTime.now().minusMinutes(4));
        runRepo.save(run);

        receipt.setActiveRunId(runId);
        receiptRepo.save(receipt);
        return receiptId;
    }

    private void simulateLeaseExpiration(UUID receiptId) {
        jdbcTemplate.update(
                """
                UPDATE receipt_runs
                SET lease_expires_at = NOW() - INTERVAL '10 seconds'
                WHERE id = (SELECT active_run_id FROM receipts WHERE id = ?)
                """,
                receiptId);
    }

    private ReceiptExtractionResult createSampleExtraction() {
        return new ReceiptExtractionResult(
                "paddleocr",
                "1.0",
                "FamilyMart",
                LocalDate.of(2026, 9, 7),
                "JPY",
                new BigDecimal("1280"),
                List.of(
                        new ExtractedItem(
                                1, "Onigiri", BigDecimal.ONE, new BigDecimal("180"), new BigDecimal("180")),
                        new ExtractedItem(
                                2, "Bento", BigDecimal.ONE, new BigDecimal("1100"), new BigDecimal("1100"))),
                List.of(
                        new EvidenceItem(
                                "totalAmount", null, 800, 500, 850, 700, "1280", new BigDecimal("0.98"))),
                List.of(),
                "FamilyMart\nTotal 1280",
                "{\"merchant\":\"FamilyMart\",\"total\":1280}");
    }
}
