package kakeibo.contexts.receipt.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptAssetRepository;
import kakeibo.contexts.receipt.application.ReceiptDraftRepository;
import kakeibo.contexts.receipt.application.ReceiptJobProcessor;
import kakeibo.contexts.receipt.application.ReceiptJsonCodec;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker;
import kakeibo.contexts.receipt.application.ReceiptRepository;
import kakeibo.contexts.receipt.application.ReceiptRunExecutionService;
import kakeibo.contexts.receipt.application.ReceiptRunLeaseManager;
import kakeibo.contexts.receipt.application.ReceiptRunRepository;
import kakeibo.contexts.receipt.application.ReceiptUserEventCursorService;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.DraftItemResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.model.ReceiptRunState;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptAssetRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptDraftItemRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptDraftRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptEventRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptEvidenceRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptExtractionRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptPageRepository;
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
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ReceiptOcrJobConsumerTest.TestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptOcrJobConsumerTest {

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
        ReceiptOcrJobConsumer.class,
        ReceiptRunExecutionService.class,
        ReceiptRunLeaseManager.class,
        ReceiptOrchestrationWorker.class,
        ReceiptUserEventCursorService.class,
        JpaReceiptRepository.class,
        JpaReceiptRunRepository.class,
        JpaReceiptAssetRepository.class,
        JpaReceiptDraftRepository.class,
        JpaReceiptDraftItemRepository.class,
        JpaReceiptExtractionRepository.class,
        JpaReceiptEvidenceRepository.class,
        JpaReceiptPageRepository.class,
        JpaReceiptEventRepository.class,
        ReceiptJsonCodec.class
    })
    static class TestConfig {
        @Bean
        public ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        public MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        public ReceiptJobProcessor receiptJobProcessor() {
            return mock(ReceiptJobProcessor.class);
        }

        @Bean
        public ReceiptOcrPort receiptOcrPort() {
            return mock(ReceiptOcrPort.class);
        }

        @Bean
        public ReceiptTextParserPort receiptTextParserPort() {
            return mock(ReceiptTextParserPort.class);
        }
    }

    @Autowired private ReceiptOcrJobConsumer consumer;
    @Autowired private ReceiptRepository receiptRepo;
    @Autowired private ReceiptRunRepository runRepo;
    @Autowired private ReceiptAssetRepository assetRepo;
    @Autowired private ReceiptDraftRepository draftRepo;
    @Autowired private ReceiptJobProcessor legacyProcessor;
    @Autowired private ReceiptOcrPort ocrPort;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Consumes queued ReceiptRun event and drives receipt to REVIEW_READY with draft")
    void onMessage_executesReceiptRun_andTransitionsToReviewReady() throws Exception {
        UUID ownerUuid = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, created_at, updated_at) VALUES (?, ?, 'hash', now(), now()) ON CONFLICT DO NOTHING",
                ownerUuid,
                ownerUuid + "@example.com");

        UUID receiptId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();

        Receipt receipt = new Receipt();
        receipt.setId(receiptId);
        receipt.setOwnerId(ownerUuid);
        receipt.setState(ReceiptState.PROCESSING);
        receipt.setActiveRunId(runId);
        receipt.setExpectedAssetCount(1);
        receipt.setCreatedAt(OffsetDateTime.now());
        receipt.setUpdatedAt(OffsetDateTime.now());
        receiptRepo.save(receipt);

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

        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(UUID.randomUUID());
        asset.setReceiptId(receiptId);
        asset.setOrdinal(1);
        asset.setFileName("receipt.jpg");
        asset.setMimeType("image/jpeg");
        asset.setObjectKey("receipts/" + ownerUuid + "/" + receiptId + "/asset.jpg");
        asset.setSha256Hash("dummy-sha256");
        asset.setSizeBytes(1024L);
        asset.setCreatedAt(OffsetDateTime.now());
        assetRepo.save(asset);

        OcrProcessingResult mockResult = createSampleLawsonOcrResult();

        when(ocrPort.process(any())).thenReturn(mockResult);

        ReceiptOcrJobQueuedEvent event =
                new ReceiptOcrJobQueuedEvent(
                        runId, receiptId, ownerUuid, asset.getObjectKey(), 1, OffsetDateTime.now());
        String payloadJson = objectMapper.writeValueAsString(event);

        consumer.onMessage(payloadJson);

        Receipt updatedReceipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(updatedReceipt.getState()).isEqualTo(ReceiptState.REVIEW_READY);
        assertThat(updatedReceipt.getCurrentDraftId()).isNotNull();
        assertThat(updatedReceipt.getMerchantSummary()).isEqualTo("Lawson Station");
        assertThat(updatedReceipt.getTotalSummary()).isEqualByComparingTo(new BigDecimal("1250.00"));

        ReceiptRun updatedRun = runRepo.findById(runId).orElseThrow();
        assertThat(updatedRun.getState()).isEqualTo(ReceiptRunState.SUCCEEDED);
        assertThat(updatedRun.getStage()).isEqualTo(ReceiptRunStage.COMPLETED);

        ReceiptDraft draft = draftRepo.findByReceiptId(receiptId).orElseThrow();
        assertThat(draft.getMerchantName()).isEqualTo("Lawson Station");
        assertThat(draft.getTotalAmount()).isEqualByComparingTo(new BigDecimal("1250.00"));
        assertThat(draft.getCurrency()).isEqualTo("JPY");

        verify(legacyProcessor, never()).process(any());
    }

    @Test
    @DisplayName("Delegates to legacy ReceiptJobProcessor when jobId is not a ReceiptRun")
    void onMessage_delegatesToReceiptJobProcessor_whenJobIdIsNotReceiptRun() throws Exception {
        UUID legacyJobId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        ReceiptOcrJobQueuedEvent event =
                new ReceiptOcrJobQueuedEvent(
                        legacyJobId, receiptId, userId, "legacy.jpg", 1, OffsetDateTime.now());
        String payloadJson = objectMapper.writeValueAsString(event);

        consumer.onMessage(payloadJson);

        verify(legacyProcessor).process(legacyJobId);
    }

    @Test
    @DisplayName("Rejects malformed JSON and throws IllegalArgumentException")
    void onMessage_rejectsMalformedJson() {
        assertThatThrownBy(() -> consumer.onMessage("not-json"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid receipt OCR payload");
    }

    private static OcrProcessingResult createSampleLawsonOcrResult() {
        String rawText = "Lawson Station 1,250 JPY";
        String rawBlocksJson = null;
        String structuredPayloadJson = null;
        String merchantName = "Lawson Station";
        LocalDate transactionDate = LocalDate.of(2026, 9, 8);
        String currency = "JPY";
        BigDecimal subtotalAmount = new BigDecimal("1136.00");
        BigDecimal taxAmount = new BigDecimal("114.00");
        BigDecimal totalAmount = new BigDecimal("1250.00");
        List<DraftItemResult> items =
                List.of(
                        new DraftItemResult(
                                "Bento", BigDecimal.ONE, new BigDecimal("850.00"), new BigDecimal("850.00")),
                        new DraftItemResult(
                                "Green Tea", BigDecimal.ONE, new BigDecimal("400.00"), new BigDecimal("400.00")));
        BigDecimal confidence = new BigDecimal("0.98");
        return new OcrProcessingResult(
                rawText,
                rawBlocksJson,
                structuredPayloadJson,
                merchantName,
                transactionDate,
                currency,
                subtotalAmount,
                taxAmount,
                totalAmount,
                items,
                Collections.emptyList(),
                confidence);
    }
}
