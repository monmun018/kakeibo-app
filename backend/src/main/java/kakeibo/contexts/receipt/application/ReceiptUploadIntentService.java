package kakeibo.contexts.receipt.application;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.receipt.domain.ReceiptUploadIntent;
import kakeibo.contexts.receipt.domain.ReceiptUploadIntentStatus;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;

/**
 * Coordinates direct-to-storage presigned upload intents, multi-asset staging promotion, and
 * completion gating before transitioning receipts to processing.
 */
@Service
public class ReceiptUploadIntentService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptUploadIntentService.class);
    private static final long NANOS_PER_MS = 1_000_000L;

    public static final long MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024L; // 10 MiB
    public static final int MAX_ASSETS = 10;
    public static final List<String> SUPPORTED_MIME_TYPES =
            List.of("image/jpeg", "image/png", "image/webp", "image/heic", "application/pdf");

    private static final String MANIFEST_COMMAND = "UPLOAD_MANIFEST";
    public static final Duration INTENT_EXPIRY = Duration.ofMinutes(30);

    public record AssetDeclaration(String fileName, String mimeType, long sizeBytes, String sha256) {
        public AssetDeclaration(String fileName, String mimeType, long sizeBytes) {
            this(fileName, mimeType, sizeBytes, null);
        }
    }

    public record UploadIntentItem(
            UUID intentId, int ordinal, String uploadUrl, String stagingKey, OffsetDateTime expiresAt) {}

    public record ReceiptUploadManifest(UUID receiptId, List<UploadIntentItem> intents) {}

    private final ReceiptRepository receiptRepo;
    private final ReceiptUploadIntentRepository intentRepo;
    private final ReceiptAssetRepository assetRepo;
    private final ReceiptRunRepository runRepo;
    private final ReceiptObjectStoragePort storagePort;
    private final ReceiptEventOutboxPort outboxPort;
    private final ReceiptCommandRepository commandRepo;
    private final ReceiptJsonCodec jsonCodec;
    private final ReceiptProcessingPolicy configuration;
    private final ReceiptMetricsPort metrics;
    private final TransactionTemplate transactionTemplate;

    public ReceiptUploadIntentService(
            ReceiptRepository receiptRepo,
            ReceiptUploadIntentRepository intentRepo,
            ReceiptAssetRepository assetRepo,
            ReceiptRunRepository runRepo,
            ReceiptObjectStoragePort storagePort,
            ReceiptEventOutboxPort outboxPort,
            ReceiptCommandRepository commandRepo,
            ReceiptJsonCodec jsonCodec,
            ReceiptProcessingPolicy configuration,
            ReceiptMetricsPort metrics,
            PlatformTransactionManager transactionManager) {
        this.receiptRepo = receiptRepo;
        this.intentRepo = intentRepo;
        this.assetRepo = assetRepo;
        this.runRepo = runRepo;
        this.storagePort = storagePort;
        this.outboxPort = outboxPort;
        this.commandRepo = commandRepo;
        this.jsonCodec = jsonCodec;
        this.configuration = configuration;
        this.metrics = metrics;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Registers a new receipt upload manifest and allocates presigned staging upload URLs.
     *
     * @param ownerId user ID owning the receipt
     * @param assets ordered declaration of files to be uploaded
     * @return manifest containing receipt ID and list of upload intent URLs
     */
    @Transactional
    public ReceiptUploadManifest registerReceiptUploadManifest(
            String ownerId, List<AssetDeclaration> assets) {
        return registerReceiptUploadManifest(ownerId, assets, null);
    }

    /** Registers or replays a manifest using an optional owner-scoped command key. */
    @Transactional
    public ReceiptUploadManifest registerReceiptUploadManifest(
            String ownerId, List<AssetDeclaration> assets, String idempotencyKey) {
        long startedNanos = System.nanoTime();
        ReceiptMetricsPort.TimerHandle timer = metrics.startTimer();
        validateDeclarations(assets);
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        boolean keyed = idempotencyKey != null && !idempotencyKey.isBlank();
        if (keyed) {
            if (idempotencyKey.length() > 120) {
                throw new IllegalArgumentException("Receipt idempotency key is too long");
            }
            String fingerprint = manifestFingerprint(assets);
            if (!commandRepo.tryInsertStarted(ownerUuid, idempotencyKey, MANIFEST_COMMAND, fingerprint)) {
                var previous = commandRepo.findByOwnerIdAndIdempotencyKey(ownerUuid, idempotencyKey)
                        .orElseThrow(() -> new IllegalStateException("Receipt command reservation is missing"));
                if (!MANIFEST_COMMAND.equals(previous.getCommandType())
                        || !fingerprint.equals(previous.getRequestHash())) {
                    throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT");
                }
                ReceiptUploadManifest manifest = jsonCodec.read(
                        previous.getStoredResponse(), new TypeReference<ReceiptUploadManifest>() {}, null);
                if (manifest == null) {
                    throw new ConflictException("IDEMPOTENCY_KEY_CONFLICT");
                }
                return manifest;
            }
        }

        // Step 2: Create root receipt aggregate
        UUID receiptId = UuidGenerator.nextUuid();
        Receipt receipt = new Receipt(receiptId, ownerUuid, ReceiptState.UPLOADING, 0L);
        receipt.setExpectedAssetCount(assets.size());
        receiptRepo.save(receipt);

        // Step 3: Allocate upload intents and presigned URLs
        List<UploadIntentItem> intentItems = new ArrayList<>();
        OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plus(INTENT_EXPIRY);

        for (int i = 0; i < assets.size(); i++) {
            int ordinal = i + 1;
            AssetDeclaration item = assets.get(i);
            UUID intentId = UuidGenerator.nextUuid();
            String stagingKey = "staging/" + ownerUuid + "/" + intentId;

            ReceiptUploadIntent intent = new ReceiptUploadIntent();
            intent.setId(intentId);
            intent.setReceiptId(receiptId);
            intent.setOrdinal(ordinal);
            intent.setStagingKey(stagingKey);
            intent.setExpectedFileName(item.fileName());
            intent.setExpectedMimeType(item.mimeType());
            intent.setExpectedSizeBytes(item.sizeBytes());
            intent.setExpiresAt(expiresAt);
            intent.setStatus(ReceiptUploadIntentStatus.PENDING);
            intent.setCreatedAt(OffsetDateTime.now());
            intent.setUpdatedAt(OffsetDateTime.now());
            intentRepo.save(intent);

            String uploadUrl =
                    storagePort.generatePresignedUploadUrl(
                            stagingKey, item.mimeType(), item.sizeBytes(), INTENT_EXPIRY);
            intentItems.add(new UploadIntentItem(intentId, ordinal, uploadUrl, stagingKey, expiresAt));
        }

        ReceiptUploadManifest manifest = new ReceiptUploadManifest(receiptId, List.copyOf(intentItems));
        if (keyed) {
            commandRepo.markSucceeded(ownerUuid, idempotencyKey, jsonCodec.write(manifest));
        }
        metrics.recordUploadStageDuration("manifest", timer);
        logUploadStage("manifest", startedNanos, assets.stream().mapToLong(AssetDeclaration::sizeBytes).sum(), assets.size());
        return manifest;
    }

    /**
     * Stores binary payload directly into staging object storage for a declared upload intent.
     *
     * @param ownerId authenticated user identifier owning the receipt
     * @param receiptId parent receipt identifier
     * @param intentId upload intent identifier
     * @param bytes raw asset binary bytes
     */
    public void storeStagingAsset(String ownerId, UUID receiptId, UUID intentId, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Asset binary content cannot be empty");
        }
        storeStagingAsset(ownerId, receiptId, intentId, new ByteArrayInputStream(bytes));
    }

    /**
     * Streams binary payload directly into staging object storage without holding a row lock
     * across file I/O, preserving owner verification, state checks, and atomic staging writes.
     */
    public void storeStagingAsset(
            String ownerId, UUID receiptId, UUID intentId, InputStream contentStream) {
        // Step 1: Validate stream presence and user ownership without locking the receipt row
        if (contentStream == null) {
            throw new IllegalArgumentException("Asset binary content cannot be empty");
        }
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        Receipt receipt =
                receiptRepo
                        .findByIdAndOwnerId(receiptId, ownerUuid)
                        .orElseThrow(() -> new IllegalArgumentException("Receipt not found: " + receiptId));

        // Step 2: Resolve upload intent and verify parent linkage and pending status
        ReceiptUploadIntent intent =
                intentRepo
                        .findById(intentId)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Upload intent not found: " + intentId));
        if (!intent.getReceiptId().equals(receiptId)) {
            throw new IllegalArgumentException(
                    "Upload intent " + intentId + " does not belong to receipt " + receiptId);
        }

        if (intent.getStatus() == ReceiptUploadIntentStatus.COMPLETED) {
            return;
        }
        requirePendingUpload(receipt, intent);

        // Step 3: Stream payload to a private temp object outside any DB lock (validates header + exact size)
        long writeStartedNanos = System.nanoTime();
        ReceiptMetricsPort.TimerHandle writeTimer = metrics.startTimer();
        String tempKey =
                storagePort.writeTempStream(
                        intent.getStagingKey(),
                        contentStream,
                        intent.getExpectedMimeType(),
                        intent.getExpectedSizeBytes());
        boolean published = false;
        try {
            AtomicBoolean didPublish = new AtomicBoolean(false);
            transactionTemplate.executeWithoutResult(
                    status -> {
                        // Step 4: Hold the parent receipt row lock only for the state recheck and
                        // atomic rename so concurrent completion cannot race with staging writes.
                        Receipt lockedReceipt =
                                receiptRepo
                                        .findByIdAndOwnerIdForUpdate(receiptId, ownerUuid)
                                        .orElseThrow(
                                                () ->
                                                        new IllegalArgumentException(
                                                                "Receipt not found: " + receiptId));
                        ReceiptUploadIntent lockedIntent =
                                intentRepo
                                        .findById(intentId)
                                        .orElseThrow(
                                                () ->
                                                        new IllegalArgumentException(
                                                                "Upload intent not found: " + intentId));
                        if (!lockedIntent.getReceiptId().equals(receiptId)) {
                            throw new IllegalArgumentException(
                                    "Upload intent "
                                            + intentId
                                            + " does not belong to receipt "
                                            + receiptId);
                        }
                        if (lockedIntent.getStatus() == ReceiptUploadIntentStatus.COMPLETED) {
                            return;
                        }
                        requirePendingUpload(lockedReceipt, lockedIntent);
                        storagePort.publishTempStagingObject(tempKey, lockedIntent.getStagingKey());
                        didPublish.set(true);
                    });
            published = didPublish.get();
        } finally {
            if (!published) {
                storagePort.delete(tempKey);
            }
        }
        if (published) {
            metrics.recordUploadStageDuration("staging_write", writeTimer);
            metrics.recordUploadBytes("staging_write", intent.getExpectedSizeBytes());
            logUploadStage("staging_write", writeStartedNanos, intent.getExpectedSizeBytes(), 1);
        }
    }

    /**
     * Marks an individual asset upload as completed, verifies/promotes its storage key, and triggers
     * background processing if all expected assets are complete.
     *
     * @param ownerId user ID owning the receipt
     * @param receiptId parent receipt ID
     * @param intentId completed intent ID
     */
    @Transactional
    public void completeAssetUpload(String ownerId, UUID receiptId, UUID intentId) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);

        // Step 1: Acquire pessimistic write lock on parent receipt to serialize concurrent asset
        // completions
        Receipt receipt =
                receiptRepo
                        .findByIdAndOwnerIdForUpdate(receiptId, ownerUuid)
                        .orElseThrow(() -> new IllegalArgumentException("Receipt not found: " + receiptId));

        // Step 2: Idempotent replay check under parent lock before accessing staging
        ReceiptUploadIntent intent =
                intentRepo
                        .findById(intentId)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Upload intent not found: " + intentId));

        if (!intent.getReceiptId().equals(receiptId)) {
            throw new IllegalArgumentException(
                    "Upload intent " + intentId + " does not belong to receipt " + receiptId);
        }

        if (intent.getStatus() == ReceiptUploadIntentStatus.COMPLETED) {
            return; // Idempotent: return without touching staging or re-promoting
        }

        requirePendingUpload(receipt, intent);

        boolean assetAlreadyExists =
                assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId).stream()
                        .anyMatch(a -> a.getOrdinal() == intent.getOrdinal());
        if (assetAlreadyExists) {
            intent.setStatus(ReceiptUploadIntentStatus.COMPLETED);
            intentRepo.save(intent);
            return;
        }

        // Step 3: Verify and promote staging object to immutable key
        long promoteStartedNanos = System.nanoTime();
        ReceiptMetricsPort.TimerHandle promoteTimer = metrics.startTimer();
        UUID assetId = intent.getId();
        String targetKey = "receipts/" + ownerUuid + "/" + receiptId + "/" + assetId;
        String sha256 =
                storagePort.verifyAndPromoteStagingObject(
                        intent.getStagingKey(),
                        targetKey,
                        intent.getExpectedMimeType(),
                        intent.getExpectedSizeBytes());
        metrics.recordUploadStageDuration("complete_verify_promote", promoteTimer);
        metrics.recordUploadBytes("complete_verify_promote", intent.getExpectedSizeBytes());
        logUploadStage("complete_verify_promote", promoteStartedNanos, intent.getExpectedSizeBytes(), 1);

        long finalizeStartedNanos = System.nanoTime();
        ReceiptMetricsPort.TimerHandle finalizeTimer = metrics.startTimer();

        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(assetId);
        asset.setReceiptId(receiptId);
        asset.setOrdinal(intent.getOrdinal());
        asset.setObjectKey(targetKey);
        asset.setSha256Hash(sha256);
        asset.setMimeType(intent.getExpectedMimeType());
        asset.setSizeBytes(intent.getExpectedSizeBytes());
        asset.setFileName(intent.getExpectedFileName());
        asset.setCreatedAt(OffsetDateTime.now());
        assetRepo.save(asset);

        intent.setStatus(ReceiptUploadIntentStatus.COMPLETED);
        intent.setCompletedAt(OffsetDateTime.now());
        intent.setUpdatedAt(OffsetDateTime.now());
        intentRepo.save(intent);

        // Step 4: Evaluate overall completion under row lock
        if (receipt.getState() != ReceiptState.UPLOADING) {
            return;
        }

        List<ReceiptUploadIntent> allIntents = intentRepo.findByReceiptIdOrderByOrdinalAsc(receiptId);
        long completedCount =
                allIntents.stream()
                        .filter(i -> i.getStatus() == ReceiptUploadIntentStatus.COMPLETED)
                        .count();

        if (completedCount == receipt.getExpectedAssetCount()) {
            UUID runId = UuidGenerator.nextUuid();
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

            receipt.setState(ReceiptState.PROCESSING);
            receipt.setActiveRunId(runId);
            receipt.setUpdatedAt(OffsetDateTime.now());
            receiptRepo.save(receipt);

            // Step 5: Enqueue background processing job via transactional outbox
            // Ensures worker cannot consume job before database transaction commits
            String primaryObjectKey =
                    assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId).stream()
                            .filter(a -> a.getOrdinal() == 1)
                            .findFirst()
                            .map(ReceiptAsset::getObjectKey)
                            .orElse(targetKey);

            outboxPort.appendJobQueued(
                    new ReceiptEventOutboxPort.JobQueuedEvent(
                            runId, receiptId, ownerUuid, primaryObjectKey, 1, OffsetDateTime.now()));
        }
        metrics.recordUploadStageDuration("complete_finalize", finalizeTimer);
        logUploadStage("complete_finalize", finalizeStartedNanos, intent.getExpectedSizeBytes(), 1);
    }

    private void logUploadStage(String stage, long startedNanos, long sizeBytes, int assetCount) {
        long durationMs = (System.nanoTime() - startedNanos) / NANOS_PER_MS;
        log.info(
                "receipt_upload_stage stage={} durationMs={} sizeBytes={} assetCount={}",
                stage,
                durationMs,
                sizeBytes,
                assetCount);
    }

    private static void requirePendingUpload(Receipt receipt, ReceiptUploadIntent intent) {
        if (receipt.getState() != ReceiptState.UPLOADING
                || intent.getStatus() != ReceiptUploadIntentStatus.PENDING
                || !intent.getExpiresAt().isAfter(OffsetDateTime.now())) {
            throw new IllegalArgumentException("Receipt upload intent is no longer pending");
        }
    }

    /** Returns the active processor's file count limit. */
    public int maxAssets() {
        return "jp-local".equalsIgnoreCase(configuration.processingMode()) ? 1 : MAX_ASSETS;
    }

    /** Returns the configured maximum, bounded by the upload and OCR contract. */
    public long maxFileSizeBytes() {
        return Math.min(configuration.maxFileSizeBytes(), MAX_FILE_SIZE_BYTES);
    }

    /** Returns configured formats that the manifest pipeline can validate. */
    public List<String> supportedMimeTypes() {
        return SUPPORTED_MIME_TYPES.stream().filter(configuration.allowedContentTypes()::contains).toList();
    }

    private void validateDeclarations(List<AssetDeclaration> assets) {
        int maxAssets = maxAssets();
        if (assets == null || assets.isEmpty() || assets.size() > maxAssets) {
            throw new IllegalArgumentException("Receipt must contain between 1 and " + maxAssets + " assets");
        }
        List<String> allowedTypes = supportedMimeTypes();
        long maxSize = maxFileSizeBytes();
        for (AssetDeclaration asset : assets) {
            if (asset == null || asset.fileName() == null || asset.fileName().isBlank()
                    || asset.fileName().length() > 255
                    || asset.fileName().chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Invalid receipt file name");
            }
            if (asset.mimeType() == null || !allowedTypes.contains(asset.mimeType())) {
                throw new IllegalArgumentException("Unsupported receipt file type");
            }
            if (asset.sizeBytes() <= 0 || asset.sizeBytes() > maxSize) {
                throw new IllegalArgumentException("File size must be between 1 and " + maxSize + " bytes");
            }
        }
    }

    private String manifestFingerprint(List<AssetDeclaration> assets) {
        try {
            byte[] metadata = jsonCodec.write(assets).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(metadata));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private UUID resolveOwnerUuid(String ownerId) {
        try {
            return UUID.fromString(ownerId);
        } catch (IllegalArgumentException e) {
            return UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        }
    }
}
