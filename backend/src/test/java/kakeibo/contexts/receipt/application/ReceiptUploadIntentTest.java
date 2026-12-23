package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.AssetDeclaration;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.ReceiptUploadManifest;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.ocr.PropertiesReceiptProcessingPolicy;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptObjectStorage;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptAssetRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptCommandRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRunRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptUploadIntentRepository;
import kakeibo.sharedkernel.application.ConflictException;
import org.junit.jupiter.api.BeforeEach;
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

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ReceiptUploadIntentTest.TestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptUploadIntentTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    static class CapturingReceiptEventOutboxPort implements ReceiptEventOutboxPort {
        final List<JobQueuedEvent> queuedJobs = new CopyOnWriteArrayList<>();
        final List<ReceiptReadyForReviewV1> reviewEvents = new CopyOnWriteArrayList<>();

        @Override
        public void appendJobQueued(JobQueuedEvent event) {
            queuedJobs.add(event);
        }

        @Override
        public void appendReadyForReview(ReceiptReadyForReviewV1 event) {
            reviewEvents.add(event);
        }
    }

    static class CapturingReceiptMetricsPort implements ReceiptMetricsPort {
        final List<String> recordedUploadStages = new CopyOnWriteArrayList<>();
        final List<Long> recordedUploadBytes = new CopyOnWriteArrayList<>();

        @Override
        public TimerHandle startTimer() {
            return new TimerHandle() {};
        }

        @Override
        public void recordQueueWait(java.time.OffsetDateTime queuedAt, java.time.OffsetDateTime startedAt) {}

        @Override
        public void recordStageDuration(String stage, TimerHandle timer) {}

        @Override
        public void recordUploadStageDuration(String stage, TimerHandle timer) {
            recordedUploadStages.add(stage);
        }

        @Override
        public void recordUploadBytes(String stage, long bytes) {
            recordedUploadBytes.add(bytes);
        }

        @Override
        public void recordConfirmDuration(TimerHandle timer) {}

        @Override
        public void recordFailure(String stage, String errorCode) {}

        @Override
        public ObservationHandle openProcessingObservation(UUID receiptId, UUID jobId) {
            return null;
        }

        @Override
        public ObservationHandle openConfirmObservation(UUID receiptId, UUID draftId) {
            return null;
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {RabbitAutoConfiguration.class})
    @EntityScan(basePackages = "kakeibo.contexts.receipt.infrastructure.persistence")
    @EnableJpaRepositories(basePackages = "kakeibo.contexts.receipt.infrastructure.persistence")
    @Import({
        ReceiptUploadIntentService.class,
        ReceiptJsonCodec.class,
        JpaReceiptCommandRepository.class,
        ReceiptObjectStorage.class,
        ReceiptOcrProperties.class,
        PropertiesReceiptProcessingPolicy.class,
        JpaReceiptRepository.class,
        JpaReceiptUploadIntentRepository.class,
        JpaReceiptAssetRepository.class,
        JpaReceiptRunRepository.class
    })
    static class TestConfig {
        @Bean
        public CapturingReceiptEventOutboxPort capturingReceiptEventOutboxPort() {
            return new CapturingReceiptEventOutboxPort();
        }

        @Bean
        public CapturingReceiptMetricsPort capturingReceiptMetricsPort() {
            return new CapturingReceiptMetricsPort();
        }
    }

    @Autowired private ReceiptUploadIntentService intentService;

    @Autowired private ReceiptRepository receiptRepo;

    @Autowired private CapturingReceiptEventOutboxPort outboxPort;

    @Autowired private CapturingReceiptMetricsPort metricsPort;

    @Autowired private ReceiptObjectStorage objectStorage;

    @Autowired private ReceiptOcrProperties ocrProperties;

    @Autowired private JdbcTemplate jdbcTemplate;

    private String seedOwner() {
        String ownerId = "owner-" + UUID.randomUUID();
        UUID ownerUuid = UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, role, base_currency) VALUES (?, ?, 'pass', 'USER', 'VND') ON CONFLICT (id) DO NOTHING",
                ownerUuid,
                "user-" + ownerUuid + "@auto.kakeibo");
        return ownerId;
    }

    @BeforeEach
    void setUp() {
        outboxPort.queuedJobs.clear();
        outboxPort.reviewEvents.clear();
        metricsPort.recordedUploadStages.clear();
        metricsPort.recordedUploadBytes.clear();
    }

    @Test
    @DisplayName("Stores binary asset in staging storage and promotes to target key upon completion")
    void storesBinaryAssetInStagingStorageAndPromotesToTargetKey() {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intentId = manifest.intents().get(0).intentId();

        byte[] content = jpeg(1024);
        intentService.storeStagingAsset(ownerId, receiptId, intentId, content);

        // Complete upload
        intentService.completeAssetUpload(ownerId, receiptId, intentId);

        Receipt after = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(after.getState()).isEqualTo(ReceiptState.PROCESSING);
    }

    @Test
    @DisplayName("Rejects intent exceeding maximum file size (10 MiB)")
    void rejectsIntentExceedingMaximumFileSize() {
        long twelveMegabytes = 12 * 1024 * 1024L;
        List<AssetDeclaration> items =
                List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", twelveMegabytes));
        assertThatThrownBy(() -> intentService.registerReceiptUploadManifest("owner-1", items))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("File size must be between 1 and 10485760 bytes");
    }

    @Test
    @DisplayName("Transitions to PROCESSING only when all assets are completed")
    void multiAssetOnlyTransitionsToProcessingWhenAllAssetsAreCompleted() {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(
                        new AssetDeclaration("front.jpg", "image/jpeg", 1024L),
                        new AssetDeclaration("back.jpg", "image/jpeg", 2048L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();

        stageAll(ownerId, manifest, items);

        // Complete asset 2 first (out of order completion)
        UUID intent2 = manifest.intents().get(1).intentId();
        intentService.completeAssetUpload(ownerId, receiptId, intent2);

        Receipt afterOne = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(afterOne.getState()).isEqualTo(ReceiptState.UPLOADING);
        assertThat(afterOne.getActiveRunId()).isNull();

        // Complete asset 1
        UUID intent1 = manifest.intents().get(0).intentId();
        intentService.completeAssetUpload(ownerId, receiptId, intent1);

        Receipt afterBoth = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(afterBoth.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(afterBoth.getActiveRunId()).isNotNull();
    }

    @Test
    @DisplayName("Concurrent asset completions do not race and get stuck in UPLOADING")
    void concurrentAssetCompletionsDoNotGetStuckInUploading() throws Exception {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(
                        new AssetDeclaration("page1.jpg", "image/jpeg", 1024L),
                        new AssetDeclaration("page2.jpg", "image/jpeg", 2048L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intent1 = manifest.intents().get(0).intentId();
        UUID intent2 = manifest.intents().get(1).intentId();

        stageAll(ownerId, manifest, items);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        Future<?> f1 =
                pool.submit(
                        () -> {
                            startLatch.await();
                            intentService.completeAssetUpload(ownerId, receiptId, intent1);
                            return null;
                        });
        Future<?> f2 =
                pool.submit(
                        () -> {
                            startLatch.await();
                            intentService.completeAssetUpload(ownerId, receiptId, intent2);
                            return null;
                        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(receipt.getActiveRunId()).isNotNull();
    }

    @Test
    @DisplayName("Missing asset does not transition to PROCESSING")
    void missingAssetDoesNotEnqueueProcessingRun() {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(
                        new AssetDeclaration("page1.jpg", "image/jpeg", 1024L),
                        new AssetDeclaration("page2.jpg", "image/jpeg", 1024L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();

        stageAll(ownerId, manifest, items);

        // Complete only page 1, never complete page 2
        intentService.completeAssetUpload(ownerId, receiptId, manifest.intents().get(0).intentId());

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.UPLOADING);
        assertThat(receipt.getActiveRunId()).isNull();
    }

    @Test
    @DisplayName(
            "Enqueues background processing job to transactional outbox when all assets completed")
    void enqueuesBackgroundProcessingJobToTransactionalOutboxWhenAllAssetsCompleted() {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intentId = manifest.intents().get(0).intentId();

        stageAll(ownerId, manifest, items);
        intentService.completeAssetUpload(ownerId, receiptId, intentId);

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(receipt.getActiveRunId()).isNotNull();

        assertThat(outboxPort.queuedJobs).hasSize(1);
        ReceiptEventOutboxPort.JobQueuedEvent job = outboxPort.queuedJobs.get(0);
        assertThat(job.receiptId()).isEqualTo(receiptId);
        assertThat(job.jobId()).isEqualTo(receipt.getActiveRunId());
        assertThat(job.attemptNo()).isEqualTo(1);
    }

    @Test
    @DisplayName("Idempotent replay of completed asset succeeds without accessing staging")
    void idempotentReplayOfCompletedAssetSucceedsWithoutAccessingStaging() {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intentId = manifest.intents().get(0).intentId();

        stageAll(ownerId, manifest, items);

        // First completion
        intentService.completeAssetUpload(ownerId, receiptId, intentId);

        Receipt receiptAfterFirst = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receiptAfterFirst.getState()).isEqualTo(ReceiptState.PROCESSING);
        int queuedJobsCount = outboxPort.queuedJobs.size();

        // Replay / retry of already completed asset (even if staging is cleaned/empty)
        intentService.completeAssetUpload(ownerId, receiptId, intentId);

        // State remains unchanged and no duplicate job enqueued
        Receipt receiptAfterReplay = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receiptAfterReplay.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(outboxPort.queuedJobs).hasSize(queuedJobsCount);
    }

    @Test
    @DisplayName("Rejects completion when intent does not belong to receipt")
    void rejectsCompletionWhenIntentBelongsToDifferentReceipt() {
        String ownerId = seedOwner();
        ReceiptUploadManifest manifest1 =
                intentService.registerReceiptUploadManifest(
                        ownerId, List.of(new AssetDeclaration("r1.jpg", "image/jpeg", 1024L)));
        ReceiptUploadManifest manifest2 =
                intentService.registerReceiptUploadManifest(
                        ownerId, List.of(new AssetDeclaration("r2.jpg", "image/jpeg", 1024L)));

        UUID receiptId1 = manifest1.receiptId();
        UUID intentId2 = manifest2.intents().get(0).intentId();

        assertThatThrownBy(() -> intentService.completeAssetUpload(ownerId, receiptId1, intentId2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not belong to receipt");
    }
    @Test
    void rejectsCompletionWithoutStagedBinary() {
        String owner = seedOwner();
        var manifest = intentService.registerReceiptUploadManifest(
                owner, List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024)));
        var intent = manifest.intents().getFirst();
        assertThatThrownBy(() -> intentService.completeAssetUpload(owner, manifest.receiptId(), intent.intentId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("staging file is missing");
        assertThat(receiptRepo.findById(manifest.receiptId()).orElseThrow().getState())
                .isEqualTo(ReceiptState.UPLOADING);
        assertThat(outboxPort.queuedJobs).isEmpty();
    }

    @Test
    void replaysManifestAndRejectsKeyReuseForDifferentContent() {
        String owner = seedOwner();
        String key = UUID.randomUUID().toString();
        var declarations = List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024, "first-hash"));
        var initial = intentService.registerReceiptUploadManifest(owner, declarations, key);
        assertThat(intentService.registerReceiptUploadManifest(owner, declarations, key))
                .isEqualTo(initial);
        var different = List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024, "second-hash"));
        assertThatThrownBy(() -> intentService.registerReceiptUploadManifest(owner, different, key))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void rejectsWrongSignatureAndExpiredIntentBeforeWriting() {
        String owner = seedOwner();
        var manifest = intentService.registerReceiptUploadManifest(
                owner, List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024)));
        var intent = manifest.intents().getFirst();
        assertThatThrownBy(() -> intentService.storeStagingAsset(
                        owner, manifest.receiptId(), intent.intentId(), new byte[1024]))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("declared file type");
        jdbcTemplate.update("UPDATE receipt_upload_intents SET expires_at = NOW() - INTERVAL '1 minute' WHERE id = ?", intent.intentId());
        assertThatThrownBy(() -> intentService.storeStagingAsset(
                        owner, manifest.receiptId(), intent.intentId(), jpeg(1024)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no longer pending");
        assertThat(objectStorage.exists(intent.stagingKey())).isFalse();
    }

    @Test
    void rejectsEmptyAndOversizedManifestsBeforeAllocatingIntents() {
        assertThatThrownBy(() -> intentService.registerReceiptUploadManifest("owner-1", List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 1 and 10");
        var assets = java.util.Collections.nCopies(
                11, new AssetDeclaration("receipt.jpg", "image/jpeg", 1024));
        assertThatThrownBy(() -> intentService.registerReceiptUploadManifest("owner-1", assets))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 1 and 10");
    }

    @Test
    void promotionReplacesAnExistingTargetAndReplaysWithoutStaging() {
        String key = "test-receipt-promotion/" + UUID.randomUUID();
        byte[] first = jpeg(8);
        byte[] replacement = jpeg(8);
        replacement[7] = 42;
        objectStorage.write(key + "/target", first);
        objectStorage.write(key + "/staging", replacement);

        String hash =
                objectStorage.verifyAndPromoteStagingObject(
                        key + "/staging", key + "/target", "image/jpeg", replacement.length);

        assertThat(objectStorage.read(key + "/target")).isEqualTo(replacement);
        assertThat(objectStorage.exists(key + "/staging")).isFalse();
        assertThat(objectStorage.verifyAndPromoteStagingObject(
                        key + "/staging", key + "/target", "image/jpeg", replacement.length))
                .isEqualTo(hash);
    }

    @Test
    @DisplayName("Concurrent staging writes preserve page ordinals and record upload metrics")
    void concurrentStagingWritesPreserveOrdinalsAndRecordMetrics() throws Exception {
        String ownerId = seedOwner();
        List<AssetDeclaration> items =
                List.of(
                        new AssetDeclaration("p1.jpg", "image/jpeg", 2048L),
                        new AssetDeclaration("p2.jpg", "image/jpeg", 3072L),
                        new AssetDeclaration("p3.jpg", "image/jpeg", 4096L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();

        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<?>> futures = new java.util.ArrayList<>();
        for (var intent : manifest.intents()) {
            byte[] payload = jpeg((int) items.get(intent.ordinal() - 1).sizeBytes());
            payload[payload.length - 1] = (byte) intent.ordinal();
            futures.add(
                    pool.submit(
                            () -> {
                                startLatch.await();
                                intentService.storeStagingAsset(
                                        ownerId,
                                        receiptId,
                                        intent.intentId(),
                                        new java.io.ByteArrayInputStream(payload));
                                return null;
                            }));
        }
        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(metricsPort.recordedUploadStages).contains("manifest", "staging_write");
        assertThat(metricsPort.recordedUploadBytes).containsExactlyInAnyOrder(2048L, 3072L, 4096L);

        // Concurrent and duplicate completions produce exactly one asset per ordinal and one job
        ExecutorService completePool = Executors.newFixedThreadPool(4);
        CountDownLatch completeLatch = new CountDownLatch(1);
        List<Future<?>> completeFutures = new java.util.ArrayList<>();
        for (var intent : manifest.intents()) {
            completeFutures.add(
                    completePool.submit(
                            () -> {
                                completeLatch.await();
                                intentService.completeAssetUpload(ownerId, receiptId, intent.intentId());
                                return null;
                            }));
        }
        // Duplicate replay of first intent racing alongside initial completions
        UUID firstIntent = manifest.intents().getFirst().intentId();
        completeFutures.add(
                completePool.submit(
                        () -> {
                            completeLatch.await();
                            intentService.completeAssetUpload(ownerId, receiptId, firstIntent);
                            return null;
                        }));
        completeLatch.countDown();
        for (Future<?> f : completeFutures) {
            f.get(10, TimeUnit.SECONDS);
        }
        completePool.shutdown();

        assertThat(receiptRepo.findById(receiptId).orElseThrow().getState())
                .isEqualTo(ReceiptState.PROCESSING);
        assertThat(outboxPort.queuedJobs).hasSize(1);
        Integer assetCount =
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM receipt_assets WHERE receipt_id = ?",
                        Integer.class,
                        receiptId);
        assertThat(assetCount).isEqualTo(3);
        List<Integer> ordinals =
                jdbcTemplate.queryForList(
                        "SELECT ordinal FROM receipt_assets WHERE receipt_id = ? ORDER BY ordinal ASC",
                        Integer.class,
                        receiptId);
        assertThat(ordinals).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("Streaming upload rejects cross-owner access and oversized payloads")
    void streamingUploadRejectsCrossOwnerAndSizeMismatch() {
        String owner = seedOwner();
        String otherOwner = seedOwner();
        var manifest =
                intentService.registerReceiptUploadManifest(
                        owner, List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024)));
        var intent = manifest.intents().getFirst();

        assertThatThrownBy(
                        () ->
                                intentService.storeStagingAsset(
                                        otherOwner,
                                        manifest.receiptId(),
                                        intent.intentId(),
                                        new java.io.ByteArrayInputStream(jpeg(1024))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Receipt not found");

        assertThatThrownBy(
                        () ->
                                intentService.storeStagingAsset(
                                        owner,
                                        manifest.receiptId(),
                                        intent.intentId(),
                                        new java.io.ByteArrayInputStream(jpeg(2048))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("size does not match");
        assertThat(objectStorage.exists(intent.stagingKey())).isFalse();
    }

    @Test
    @DisplayName("Concurrent staging rewrite and completion always persist matching bytes and SHA-256")
    void concurrentStagingOverwriteMatchesPersistedSha256() throws Exception {
        int payloadSize = 64 * 1024;
        byte[] first = jpeg(payloadSize);
        byte[] second = jpeg(payloadSize);
        first[payloadSize - 1] = 0x11;
        second[payloadSize - 1] = 0x22;
        String firstHash = sha256Hex(first);
        String secondHash = sha256Hex(second);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 12; i++) {
                String owner = seedOwner();
                var manifest =
                        intentService.registerReceiptUploadManifest(
                                owner, List.of(new AssetDeclaration("race.jpg", "image/jpeg", payloadSize)));
                UUID receiptId = manifest.receiptId();
                var intent = manifest.intents().getFirst();
                intentService.storeStagingAsset(owner, receiptId, intent.intentId(), first);

                CountDownLatch start = new CountDownLatch(1);
                Future<?> writer =
                        pool.submit(
                                () -> {
                                    start.await();
                                    intentService.storeStagingAsset(
                                            owner,
                                            receiptId,
                                            intent.intentId(),
                                            new ByteArrayInputStream(second));
                                    return null;
                                });
                Future<?> completer =
                        pool.submit(
                                () -> {
                                    start.await();
                                    intentService.completeAssetUpload(owner, receiptId, intent.intentId());
                                    return null;
                                });
                start.countDown();
                writer.get(10, TimeUnit.SECONDS);
                completer.get(10, TimeUnit.SECONDS);

                var row =
                        jdbcTemplate.queryForMap(
                                "SELECT object_key, sha256_hash FROM receipt_assets WHERE receipt_id = ?",
                                receiptId);
                String objectKey = (String) row.get("object_key");
                String persistedHash = (String) row.get("sha256_hash");
                byte[] storedBytes = objectStorage.read(objectKey);
                assertThat(sha256Hex(storedBytes)).isEqualTo(persistedHash);
                assertThat(persistedHash).isIn(firstHash, secondHash);
                assertThat(objectStorage.exists(intent.stagingKey())).isFalse();
            }
        } finally {
            pool.shutdownNow();
        }

        Path storageRoot = Paths.get(ocrProperties.getStorageRoot());
        try (var stream = Files.walk(storageRoot)) {
            List<Path> leftovers =
                    stream.filter(path -> path.getFileName().toString().endsWith(".tmp")).toList();
            assertThat(leftovers).isEmpty();
        }
    }

    @Test
    @DisplayName("Storage promotion snapshots staging before hashing under concurrent overwrites")
    void storagePromotionSnapshotsBeforeHashingUnderConcurrentOverwrite() throws Exception {
        int payloadSize = 128 * 1024;
        byte[] first = jpeg(payloadSize);
        byte[] second = jpeg(payloadSize);
        first[payloadSize - 1] = 0x33;
        second[payloadSize - 1] = 0x44;
        String firstHash = sha256Hex(first);
        String secondHash = sha256Hex(second);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 12; i++) {
                String prefix = "test-toctou/" + UUID.randomUUID();
                String stagingKey = prefix + "/staging";
                String targetKey = prefix + "/target";
                objectStorage.write(stagingKey, first);

                AtomicBoolean stop = new AtomicBoolean(false);
                Future<?> writer =
                        pool.submit(
                                () -> {
                                    boolean flip = true;
                                    while (!stop.get()) {
                                        byte[] payload = flip ? second : first;
                                        objectStorage.writeStream(
                                                stagingKey,
                                                new ByteArrayInputStream(payload),
                                                "image/jpeg",
                                                payloadSize);
                                        flip = !flip;
                                    }
                                    return null;
                                });
                try {
                    String returnedHash =
                            objectStorage.verifyAndPromoteStagingObject(
                                    stagingKey, targetKey, "image/jpeg", payloadSize);
                    byte[] targetBytes = objectStorage.read(targetKey);
                    assertThat(sha256Hex(targetBytes)).isEqualTo(returnedHash);
                    assertThat(returnedHash).isIn(firstHash, secondHash);
                } finally {
                    stop.set(true);
                    writer.get(10, TimeUnit.SECONDS);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private void stageAll(String owner, ReceiptUploadManifest manifest, List<AssetDeclaration> items) {
        for (var intent : manifest.intents()) {
            var content = jpeg((int) items.get(intent.ordinal() - 1).sizeBytes());
            intentService.storeStagingAsset(owner, manifest.receiptId(), intent.intentId(), content);
        }
    }

    private static byte[] jpeg(int size) {
        byte[] content = new byte[size];
        content[0] = (byte) 0xff;
        content[1] = (byte) 0xd8;
        content[2] = (byte) 0xff;
        return content;
    }
}
